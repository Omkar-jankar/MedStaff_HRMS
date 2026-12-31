package com.example.presentation.rosters

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Publish
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.CalendarOffPolicy
import com.example.domain.usecase.DutyRosterPolicy
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.models.DutyRoster
import com.example.models.DutyRosterCalendarMode
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterFilter
import com.example.models.DutyRosterHistoryEntry
import com.example.models.DutyRosterStatus
import com.example.models.RosterWorkspaceTab
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgEmptyCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DutyRosterWorkspaceScreen(
    state: DutyRosterUiState,
    canManage: Boolean,
    onTabSelected: (RosterWorkspaceTab) -> Unit,
    onCalendarModeSelected: (DutyRosterCalendarMode) -> Unit,
    onRosterSelected: (String) -> Unit,
    onFilterChanged: ((DutyRosterFilter) -> DutyRosterFilter) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onCreateRoster: () -> Unit,
    onEditRoster: (DutyRoster) -> Unit,
    onScheduleEntry: (DutyRoster, String?) -> Unit,
    onBulkSchedule: (DutyRoster) -> Unit,
    onReviewConflicts: (DutyRoster) -> Unit,
    onPreviewPublish: (DutyRoster) -> Unit,
    onReviseRoster: (DutyRoster, String) -> Unit,
    onArchiveRoster: (DutyRoster, String) -> Unit,
    onCancelEntry: (DutyRoster, DutyRosterEntry, String) -> Unit,
    onOpenHistory: (DutyRoster) -> Unit,
    onDismissHistory: () -> Unit,
    onBackClicked: () -> Unit,
    openShortageDates: Set<String> = emptySet(),
) {
    BackHandler(onBack = onBackClicked)
    var inspectedDateIso by remember { mutableStateOf<String?>(null) }
    var reviseTarget by remember { mutableStateOf<DutyRoster?>(null) }
    var archiveTarget by remember { mutableStateOf<DutyRoster?>(null) }
    var cancelTarget by remember { mutableStateOf<DutyRosterEntry?>(null) }
    var reasonInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dr_workspace_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("dr_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (canManage) {
                        IconButton(onClick = onCreateRoster, modifier = Modifier.testTag("dr_create_roster_button")) {
                            Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.dr_create_action), tint = NavyPrimary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
                TabRow(selectedTabIndex = state.activeTab.ordinal) {
                    RosterWorkspaceTab.entries.forEach { tab ->
                        Tab(
                            selected = state.activeTab == tab,
                            onClick = { onTabSelected(tab) },
                            text = { Text(tab.label, maxLines = 1) },
                            modifier = Modifier.testTag("dr_tab_${tab.name}"),
                        )
                    }
                }

                when (state.activeTab) {
                    RosterWorkspaceTab.ROSTERS -> RostersListTab(
                        state = state,
                        canManage = canManage,
                        onRosterSelected = onRosterSelected,
                        onCreateRoster = onCreateRoster,
                        onEditRoster = onEditRoster,
                        onScheduleEntry = onScheduleEntry,
                        onBulkSchedule = onBulkSchedule,
                        onReviewConflicts = onReviewConflicts,
                        onPreviewPublish = onPreviewPublish,
                        onReviseClicked = { reasonInput = ""; reviseTarget = it },
                        onArchiveClicked = { reasonInput = ""; archiveTarget = it },
                        onOpenHistory = onOpenHistory,
                    )
                    RosterWorkspaceTab.CALENDAR -> RosterCalendarTab(
                        state = state,
                        canManage = canManage,
                        onModeSelected = onCalendarModeSelected,
                        onFilterChanged = onFilterChanged,
                        onShiftMonth = onShiftMonth,
                        onInspectDate = { inspectedDateIso = it },
                        onCancelEntry = { reasonInput = ""; cancelTarget = it },
                        openShortageDates = openShortageDates,
                    )
                    RosterWorkspaceTab.CONFLICTS -> RosterConflictsTab(
                        state = state,
                        canManage = canManage,
                        onReviewConflicts = onReviewConflicts,
                    )
                    RosterWorkspaceTab.STATS -> RosterStatsTab(state = state)
                }
            }
        }
    }

    inspectedDateIso?.let { dateIso ->
        val dayEntries = state.filteredEntries.filter { it.dutyDateIso == dateIso }
        val dayHols = remember(state.holidays, dateIso) {
            val y = dateIso.take(4).toIntOrNull() ?: 2027
            CalendarOffPolicy.resolveHolidaysForYear(state.holidays, y).filter { it.effectiveDateIso == dateIso }
        }
        AlertDialog(
            onDismissRequest = { inspectedDateIso = null },
            title = { Text("Duties on $dateIso", fontFamily = JetBrainsMono) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dayHols.forEach { rh ->
                        StatusPillCustom("Holiday: ${rh.sourceHoliday.name}", StatusReadyBg, StatusReadyFg)
                    }
                    if (dayEntries.isEmpty()) {
                        Text("No employees scheduled for this date.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        dayEntries.forEach { e ->
                            Text(
                                "${e.employeeName} (${e.employeeCode}) · ${e.shiftCode} ${DutyRosterPolicy.dutyTimeWindowLabel(e)} [${e.dutyStatus}]",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val r = state.selectedRoster
                if (canManage && r != null && !r.isArchived()) {
                    TextButton(onClick = { inspectedDateIso = null; onScheduleEntry(r, dateIso) }) {
                        Text("Schedule Duty")
                    }
                }
            },
            dismissButton = { TextButton(onClick = { inspectedDateIso = null }) { Text("Close") } },
        )
    }

    reviseTarget?.let { r ->
        ReasonConfirmDialog(
            title = "Revise Published Roster",
            message = "Open Revision ${r.revision + 1} for ${r.name}. Original published history is preserved.",
            reason = reasonInput,
            onReasonChanged = { reasonInput = it },
            confirmLabel = "Open Revision",
            onConfirm = { onReviseRoster(r, reasonInput); reviseTarget = null },
            onDismiss = { reviseTarget = null },
        )
    }

    archiveTarget?.let { r ->
        ReasonConfirmDialog(
            title = "Archive Duty Roster",
            message = "Archive ${r.name}? Data and history are preserved permanently; the department/month lock will be released.",
            reason = reasonInput,
            onReasonChanged = { reasonInput = it },
            confirmLabel = "Archive",
            onConfirm = { onArchiveRoster(r, reasonInput); archiveTarget = null },
            onDismiss = { archiveTarget = null },
        )
    }

    cancelTarget?.let { entry ->
        val r = state.selectedRoster
        if (r != null) {
            ReasonConfirmDialog(
                title = "Cancel Duty Entry",
                message = "Cancel ${entry.shiftCode} for ${entry.employeeName} on ${entry.dutyDateIso}? This delegates cancellation to Phase 12 shift assignments.",
                reason = reasonInput,
                onReasonChanged = { reasonInput = it },
                confirmLabel = "Cancel Duty",
                onConfirm = { onCancelEntry(r, entry, reasonInput); cancelTarget = null },
                onDismiss = { cancelTarget = null },
            )
        }
    }

    if (state.showHistoryDialog) {
        RosterHistoryDialog(
            title = state.historyTitle,
            entries = state.history,
            onDismiss = onDismissHistory,
        )
    }
}

@Composable
private fun RostersListTab(
    state: DutyRosterUiState,
    canManage: Boolean,
    onRosterSelected: (String) -> Unit,
    onCreateRoster: () -> Unit,
    onEditRoster: (DutyRoster) -> Unit,
    onScheduleEntry: (DutyRoster, String?) -> Unit,
    onBulkSchedule: (DutyRoster) -> Unit,
    onReviewConflicts: (DutyRoster) -> Unit,
    onPreviewPublish: (DutyRoster) -> Unit,
    onReviseClicked: (DutyRoster) -> Unit,
    onArchiveClicked: (DutyRoster) -> Unit,
    onOpenHistory: (DutyRoster) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("dr_rosters_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (canManage) {
            item {
                Button(
                    onClick = onCreateRoster,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dr_new_roster_cta"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.dr_create_action))
                }
            }
        }
        if (state.rosters.isEmpty()) {
            item { OrgEmptyCard(Icons.Outlined.CalendarMonth, "No Monthly Duty Rosters", "Create a draft roster to schedule active employees using Phase 11 shifts and Phase 12 assignments.") }
        } else {
            items(state.rosters, key = { it.id }) { roster ->
                val isSelected = roster.id == state.selectedRosterId
                val (bg, fg) = when (roster.parsedStatus()) {
                    DutyRosterStatus.DRAFT -> StatusWarningBg to StatusWarningFg
                    DutyRosterStatus.PUBLISHED -> StatusVerifiedBg to StatusVerifiedFg
                    DutyRosterStatus.ARCHIVED -> StatusReadyBg to StatusReadyFg
                }
                FoundationCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRosterSelected(roster.id) }
                        .testTag("dr_roster_card_${roster.id}"),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(roster.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = if (isSelected) NavyPrimary else MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "${DutyRosterPolicy.monthDisplayName(roster.rosterMonth)} ${roster.rosterYear} · ${roster.departmentName} · Rev ${roster.revision}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MedicalTeal,
                                )
                            }
                            StatusPillCustom(roster.parsedStatus().label, bg, fg)
                        }
                        Text(
                            "${roster.entryCount} duties · ${roster.scheduledEmployeeCount} staff · ${roster.pendingConflictCount} pending conflict(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (canManage && !roster.isArchived()) {
                                OutlinedButton(onClick = { onRosterSelected(roster.id); onScheduleEntry(roster, null) }, modifier = Modifier.height(48.dp).testTag("dr_schedule_btn_${roster.id}")) {
                                    Text("Schedule")
                                }
                                OutlinedButton(onClick = { onRosterSelected(roster.id); onBulkSchedule(roster) }, modifier = Modifier.height(48.dp).testTag("dr_bulk_btn_${roster.id}")) {
                                    Icon(Icons.Outlined.GroupAdd, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Bulk")
                                }
                            }
                            if (canManage && roster.isDraft()) {
                                OutlinedButton(onClick = { onEditRoster(roster) }, modifier = Modifier.height(48.dp)) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit")
                                }
                                Button(
                                    onClick = { onRosterSelected(roster.id); onPreviewPublish(roster) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.height(48.dp).testTag("dr_publish_btn_${roster.id}"),
                                ) {
                                    Icon(Icons.Outlined.Publish, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Publish")
                                }
                            }
                            if (canManage && roster.isPublished()) {
                                OutlinedButton(onClick = { onReviseClicked(roster) }, modifier = Modifier.height(48.dp).testTag("dr_revise_btn_${roster.id}")) {
                                    Text("Revise")
                                }
                            }
                            if (canManage && roster.pendingConflictCount > 0) {
                                OutlinedButton(onClick = { onRosterSelected(roster.id); onReviewConflicts(roster) }, modifier = Modifier.height(48.dp)) {
                                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarningFg)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Conflicts")
                                }
                            }
                            TextButton(onClick = { onOpenHistory(roster) }, modifier = Modifier.height(48.dp).testTag("dr_history_btn_${roster.id}")) {
                                Icon(Icons.Outlined.History, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("History")
                            }
                            if (canManage && !roster.isArchived()) {
                                TextButton(onClick = { onArchiveClicked(roster) }, modifier = Modifier.height(48.dp).testTag("dr_archive_btn_${roster.id}")) {
                                    Icon(Icons.Outlined.Archive, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Archive")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RosterCalendarTab(
    state: DutyRosterUiState,
    canManage: Boolean,
    onModeSelected: (DutyRosterCalendarMode) -> Unit,
    onFilterChanged: ((DutyRosterFilter) -> DutyRosterFilter) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onInspectDate: (String) -> Unit,
    onCancelEntry: (DutyRosterEntry) -> Unit,
    openShortageDates: Set<String> = emptySet(),
) {
    val activeRoster = state.selectedRoster
    val dates = remember(activeRoster, state.filter.year, state.filter.month, state.calendarMode, state.anchorDateIso) {
        val y = activeRoster?.rosterYear ?: state.filter.year
        val m = activeRoster?.rosterMonth ?: state.filter.month
        when (state.calendarMode) {
            DutyRosterCalendarMode.WEEKLY -> ShiftAssignmentPolicy.weekDatesContaining(state.anchorDateIso)
            DutyRosterCalendarMode.DAILY -> listOf(state.anchorDateIso)
            else -> DutyRosterPolicy.monthDates(y, m)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("dr_calendar_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onShiftMonth(-1) }) { Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous month") }
                Text(
                    activeRoster?.let { "${it.name} (${DutyRosterPolicy.monthDisplayName(it.rosterMonth)} ${it.rosterYear})" }
                        ?: "${DutyRosterPolicy.monthDisplayName(state.filter.month)} ${state.filter.year}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = NavyPrimary,
                )
                IconButton(onClick = { onShiftMonth(1) }) { Icon(Icons.Outlined.ChevronRight, contentDescription = "Next month") }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DutyRosterCalendarMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.calendarMode == mode,
                        onClick = { onModeSelected(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("dr_cal_mode_${mode.name}"),
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = state.filter.searchQuery,
                onValueChange = { q -> onFilterChanged { it.copy(searchQuery = q) } },
                label = { Text("Search employee or shift") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.filter.departmentId == null,
                    onClick = { onFilterChanged { it.copy(departmentId = null) } },
                    label = { Text("All Depts") },
                )
                state.departments.forEach { dept ->
                    FilterChip(
                        selected = state.filter.departmentId == dept.id,
                        onClick = { onFilterChanged { it.copy(departmentId = if (it.departmentId == dept.id) null else dept.id) } },
                        label = { Text(dept.name) },
                    )
                }
            }
        }

        when (state.calendarMode) {
            DutyRosterCalendarMode.EMPLOYEE -> {
                val grouped = state.filteredEntries.groupBy { "${it.employeeName} (${it.employeeCode})" }
                if (grouped.isEmpty()) item { OrgEmptyCard(Icons.Outlined.CalendarMonth, "No Duties", "No scheduled duties match the current filter.") }
                grouped.forEach { (label, list) ->
                    item {
                        GroupEntriesCard(title = label, entries = list, canManage = canManage && activeRoster?.isArchived() != true, onCancelEntry = onCancelEntry)
                    }
                }
            }
            DutyRosterCalendarMode.DEPARTMENT -> {
                val grouped = state.filteredEntries.groupBy { it.departmentName?.takeIf { n -> n.isNotBlank() } ?: "General" }
                if (grouped.isEmpty()) item { OrgEmptyCard(Icons.Outlined.CalendarMonth, "No Duties", "No scheduled duties match the current filter.") }
                grouped.forEach { (label, list) ->
                    item {
                        GroupEntriesCard(title = label, entries = list, canManage = canManage && activeRoster?.isArchived() != true, onCancelEntry = onCancelEntry)
                    }
                }
            }
            DutyRosterCalendarMode.SHIFT -> {
                val grouped = state.filteredEntries.groupBy { "${it.shiftCode} · ${it.shiftName}" }
                if (grouped.isEmpty()) item { OrgEmptyCard(Icons.Outlined.CalendarMonth, "No Duties", "No scheduled duties match the current filter.") }
                grouped.forEach { (label, list) ->
                    item {
                        GroupEntriesCard(title = label, entries = list, canManage = canManage && activeRoster?.isArchived() != true, onCancelEntry = onCancelEntry)
                    }
                }
            }
            else -> items(dates, key = { it }) { dateIso ->
                val dayItems = state.filteredEntries.filter { it.dutyDateIso == dateIso }
                val yr = dateIso.take(4).toIntOrNull() ?: 2027
                val hols = CalendarOffPolicy.resolveHolidaysForYear(state.holidays, yr).filter { it.effectiveDateIso == dateIso }
                FoundationCard(modifier = Modifier.fillMaxWidth().clickable { onInspectDate(dateIso) }.testTag("dr_day_$dateIso")) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(dateIso, fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (dateIso in openShortageDates) StatusPillCustom("Shortage", StatusErrorBg, StatusErrorFg)
                                if (hols.isNotEmpty()) StatusPillCustom("Holiday", StatusReadyBg, StatusReadyFg)
                                StatusPillCustom("${dayItems.size} duty", if (dayItems.isEmpty()) StatusWarningBg else StatusVerifiedBg, if (dayItems.isEmpty()) StatusWarningFg else StatusVerifiedFg)
                            }
                        }
                        if (dayItems.isEmpty()) {
                            Text("Unassigned duty slot — tap to inspect or schedule.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            dayItems.forEach { e ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${e.employeeName} (${e.employeeCode}) · ${e.shiftCode}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                        Text("${DutyRosterPolicy.dutyTimeWindowLabel(e)} · Ref: ${e.assignmentId.take(10)}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (e.hasConflict()) {
                                        StatusPillCustom(e.parsedConflictType().label, StatusWarningBg, StatusWarningFg)
                                    } else if (!e.isScheduled()) {
                                        StatusPillCustom(e.dutyStatus, StatusErrorBg, StatusErrorFg)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupEntriesCard(
    title: String,
    entries: List<DutyRosterEntry>,
    canManage: Boolean,
    onCancelEntry: (DutyRosterEntry) -> Unit,
) {
    FoundationCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
            entries.forEach { e ->
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), shape = RoundedCornerShape(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${e.dutyDateIso} · ${e.shiftCode} · ${e.employeeName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text("${DutyRosterPolicy.dutyTimeWindowLabel(e)} · Break ${e.breakDurationMinutes}m · Leave: ${e.leaveAvailability}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (canManage && e.isScheduled()) {
                            TextButton(onClick = { onCancelEntry(e) }, modifier = Modifier.height(48.dp)) { Text("Cancel", color = StatusErrorFg) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RosterConflictsTab(
    state: DutyRosterUiState,
    canManage: Boolean,
    onReviewConflicts: (DutyRoster) -> Unit,
) {
    val conflicts = state.pendingConflicts
    val r = state.selectedRoster
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("dr_conflicts_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (canManage && r != null && conflicts.isNotEmpty()) {
            item {
                Button(
                    onClick = { onReviewConflicts(r) },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dr_open_conflict_review_btn"),
                ) {
                    Text("Review ${conflicts.size} Conflict(s)")
                }
            }
        }
        if (conflicts.isEmpty()) {
            item { OrgEmptyCard(Icons.Outlined.WarningAmber, "No Calendar Conflicts", "Duties overlapping Phase 13 holidays or weekly offs will appear here for review.") }
        } else {
            items(conflicts, key = { it.id }) { e ->
                FoundationCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${e.employeeName} · ${e.dutyDateIso}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(e.parsedReviewDecision().label, StatusWarningBg, StatusWarningFg)
                        }
                        Text("${e.parsedConflictType().label}: ${e.conflictDetails.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                        Text("Leave availability: ${e.leaveAvailability}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun RosterStatsTab(state: DutyRosterUiState) {
    val s = state.stats
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("dr_stats_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            FoundationCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Roster Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                    StatLine("Publication Status", s.publicationStatusLabel)
                    StatLine("Total Employees Scheduled", s.totalEmployeesScheduled.toString())
                    StatLine("Total Duty Assignments", s.totalDutyAssignments.toString())
                    StatLine("Unassigned Duty Slots", s.unassignedDutySlots.toString())
                    StatLine("Pending Conflict Reviews", s.pendingConflictReviews.toString())
                    StatLine("Leave Availability Integration", "NOT_VERIFIED")
                }
            }
        }
        if (s.deptCounts.isNotEmpty()) {
            item {
                FoundationCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Department-wise Duty Count", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        s.deptCounts.forEach { (k, v) -> StatLine(k, v.toString()) }
                    }
                }
            }
        }
        if (s.shiftCounts.isNotEmpty()) {
            item {
                FoundationCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Shift-wise Duty Count", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        s.shiftCounts.forEach { (k, v) -> StatLine(k, v.toString()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = JetBrainsMono, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
    }
}

@Composable
private fun ReasonConfirmDialog(
    title: String,
    message: String,
    reason: String,
    onReasonChanged: (String) -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = reason,
                    onValueChange = onReasonChanged,
                    label = { Text("Reason (required, 3+ chars)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = reason.trim().length >= 3, onClick = onConfirm) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun RosterHistoryDialog(
    title: String,
    entries: List<DutyRosterHistoryEntry>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("History · $title") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entries.isEmpty()) {
                    Text("No history records found.", style = MaterialTheme.typography.bodySmall)
                } else {
                    entries.take(15).forEach { h ->
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), shape = RoundedCornerShape(8.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${h.action} (Rev ${h.revision})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(h.newSummary, style = MaterialTheme.typography.labelSmall)
                                if (!h.reason.isNullOrBlank()) Text("Reason: ${h.reason}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                                Text("By ${h.actorLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
