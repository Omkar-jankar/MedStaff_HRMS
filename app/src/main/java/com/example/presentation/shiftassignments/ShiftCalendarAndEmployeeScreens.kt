package com.example.presentation.shiftassignments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.domain.usecase.ShiftPolicy
import com.example.models.EmployeeShiftScheduleSummary
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentHistoryEntry
import com.example.models.ShiftCalendarViewMode
import com.example.models.ShiftScheduleGrouping
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgEmptyCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.utils.DateTimeUtils

@Composable
fun ShiftCalendarScreen(
    assignments: List<ShiftAssignment>,
    anchorDateIso: String,
    mode: ShiftCalendarViewMode,
    grouping: ShiftScheduleGrouping,
    canManage: Boolean,
    onModeChanged: (ShiftCalendarViewMode) -> Unit,
    onGroupingChanged: (ShiftScheduleGrouping) -> Unit,
    onShiftAnchorDate: (Int) -> Unit,
    onAddForDate: (String) -> Unit,
    onEditClicked: (ShiftAssignment) -> Unit,
    onHistoryClicked: (ShiftAssignment) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val visibleDates = remember(anchorDateIso, mode) {
        when (mode) {
            ShiftCalendarViewMode.DAILY -> listOf(anchorDateIso)
            ShiftCalendarViewMode.WEEKLY -> ShiftAssignmentPolicy.weekDatesContaining(anchorDateIso)
            ShiftCalendarViewMode.MONTHLY -> ShiftAssignmentPolicy.monthDatesContaining(anchorDateIso)
        }
    }
    val stepDays = when (mode) {
        ShiftCalendarViewMode.DAILY -> 1
        ShiftCalendarViewMode.WEEKLY -> 7
        ShiftCalendarViewMode.MONTHLY -> 30
    }

    Column(modifier = modifier.fillMaxSize()) {
        AssignmentTopBar(
            title = stringResource(R.string.sa_calendar_title),
            subtitle = "${visibleDates.first()} → ${visibleDates.last()}",
            onBack = onBackClicked,
            action = if (canManage) {
                {
                    IconButton(onClick = { onAddForDate(anchorDateIso) }, modifier = Modifier.testTag("sa_cal_add_button")) {
                        Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.sa_assign_action), tint = NavyPrimary)
                    }
                }
            } else null,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("sa_calendar_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onShiftAnchorDate(-stepDays) }, modifier = Modifier.testTag("sa_cal_prev")) {
                        Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous")
                    }
                    Text(anchorDateIso, fontFamily = JetBrainsMono, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { onShiftAnchorDate(stepDays) }, modifier = Modifier.testTag("sa_cal_next")) {
                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Next")
                    }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShiftCalendarViewMode.entries.forEach { m ->
                        FilterChip(selected = mode == m, onClick = { onModeChanged(m) }, label = { Text(m.label) }, modifier = Modifier.testTag("sa_cal_mode_${m.name}"))
                    }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShiftScheduleGrouping.entries.forEach { g ->
                        FilterChip(selected = grouping == g, onClick = { onGroupingChanged(g) }, label = { Text(g.label) })
                    }
                }
            }

            items(visibleDates, key = { it }) { dateIso ->
                val dayItems = ShiftAssignmentPolicy.assignmentsOnDate(assignments, dateIso)
                FoundationCard {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(dateIso, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                            StatusPillCustom(
                                label = dayItems.size.toString(),
                                containerColor = if (dayItems.isEmpty()) StatusReadyBg else StatusVerifiedBg,
                                contentColor = if (dayItems.isEmpty()) StatusReadyFg else StatusVerifiedFg,
                            )
                        }
                        if (dayItems.isEmpty()) {
                            Text(stringResource(R.string.sa_cal_no_shifts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val grouped = dayItems.groupBy {
                                when (grouping) {
                                    ShiftScheduleGrouping.EMPLOYEE -> "${it.employeeName} (${it.employeeCode})"
                                    ShiftScheduleGrouping.DEPARTMENT -> it.departmentName?.takeIf { d -> d.isNotBlank() } ?: it.departmentId ?: "General"
                                    ShiftScheduleGrouping.SHIFT -> "${it.shiftCode} · ${it.shiftName}"
                                }
                            }
                            grouped.forEach { (groupLabel, list) ->
                                Text(groupLabel, style = MaterialTheme.typography.labelMedium, color = MedicalTeal, fontWeight = FontWeight.Medium)
                                list.forEach { a ->
                                    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), shape = RoundedCornerShape(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${a.shiftCode} · ${a.employeeName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                                Text(ShiftAssignmentPolicy.effectiveShiftWindowLabel(a), fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (!a.isActive()) {
                                                StatusPillCustom(a.parsedStatus().label, StatusErrorBg, StatusErrorFg)
                                            } else if (canManage) {
                                                IconButton(onClick = { onEditClicked(a) }) {
                                                    Icon(Icons.Outlined.Schedule, contentDescription = stringResource(R.string.sa_edit_action), tint = NavyPrimary)
                                                }
                                            } else {
                                                IconButton(onClick = { onHistoryClicked(a) }) {
                                                    Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.shift_history_action), tint = MedicalTeal)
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
        }
    }
}

@Composable
fun EmployeeShiftScheduleScreen(
    summary: EmployeeShiftScheduleSummary,
    todayIso: String,
    onViewHistory: (ShiftAssignment) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.sa_emp_tab_today),
        stringResource(R.string.sa_emp_tab_upcoming),
        stringResource(R.string.sa_emp_tab_weekly),
        stringResource(R.string.sa_emp_tab_monthly),
        stringResource(R.string.sa_emp_tab_history),
    )
    val items = when (selectedTab) {
        0 -> summary.todayAssignments
        1 -> summary.upcomingAssignments
        2 -> summary.weeklyAssignments
        3 -> summary.monthlyAssignments
        else -> summary.historyAssignments
    }

    Column(modifier = modifier.fillMaxSize()) {
        AssignmentTopBar(
            title = stringResource(R.string.sa_emp_schedule_title),
            subtitle = stringResource(R.string.sa_emp_readonly_note, todayIso),
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("sa_employee_schedule_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tabs.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            label = { Text(label) },
                            modifier = Modifier.testTag("sa_emp_tab_$idx"),
                        )
                    }
                }
            }
            if (items.isEmpty()) {
                item {
                    OrgEmptyCard(
                        icon = Icons.Outlined.CalendarMonth,
                        title = tabs[selectedTab],
                        desc = stringResource(R.string.sa_emp_empty_schedule),
                    )
                }
            } else {
                items(items, key = { it.id }) { a ->
                    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("sa_emp_item_${a.id}")) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${a.shiftName} (${a.shiftCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                StatusPillCustom(
                                    label = a.parsedStatus().label,
                                    containerColor = if (a.isActive()) StatusVerifiedBg else StatusErrorBg,
                                    contentColor = if (a.isActive()) StatusVerifiedFg else StatusErrorFg,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = ShiftAssignmentPolicy.effectiveShiftWindowLabel(a),
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = NavyPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (a.overnight) {
                                    StatusPillCustom(stringResource(R.string.shift_overnight_badge), MedicalTealContainer, OnMedicalTealContainer)
                                }
                            }
                            Text("${a.startDateIso} → ${a.endDateIso} · ${a.hospitalTimezone}", style = MaterialTheme.typography.bodySmall, color = MedicalTeal)
                            Text(
                                text = "Net: ${ShiftPolicy.formatMinutesAsHours(a.netWorkingMinutes)} · Paid break: ${a.paidBreakMinutes}m · Unpaid break: ${a.unpaidBreakMinutes}m",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (a.breaks.isNotEmpty()) {
                                a.breaks.forEach { b ->
                                    Text(
                                        text = "• ${b.label}: ${b.durationMinutes}m (${b.parsedBreakType().label})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onViewHistory(a) },
                                modifier = Modifier.align(Alignment.End).height(48.dp),
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.shift_history_action), tint = NavyPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ShiftAssignmentHistoryScreen(
    assignment: ShiftAssignment?,
    entries: List<ShiftAssignmentHistoryEntry>,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    Column(modifier = modifier.fillMaxSize()) {
        AssignmentTopBar(
            title = stringResource(R.string.sa_history_title),
            subtitle = assignment?.let { "${it.employeeName} · ${it.shiftCode}" },
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("sa_history_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (entries.isEmpty()) {
                item {
                    OrgEmptyCard(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.sa_history_title),
                        desc = stringResource(R.string.shift_history_empty),
                    )
                }
            } else {
                items(entries, key = { it.id }) { e ->
                    FoundationCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(e.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                                Text(DateTimeUtils.formatTimestamp(e.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${e.actorLabel} (${e.actorRole})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (e.previousShiftSummary.isNotBlank()) {
                                Text("Before: ${e.previousShiftSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (e.newShiftSummary.isNotBlank()) {
                                Text("After: ${e.newShiftSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                            if (!e.reason.isNullOrBlank()) {
                                Text("Reason: ${e.reason}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                            }
                        }
                    }
                }
            }
        }
    }
}
