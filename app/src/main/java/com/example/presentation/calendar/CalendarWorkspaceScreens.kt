package com.example.presentation.calendar

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Loop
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
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.CalendarOffPolicy
import com.example.models.CalendarHistoryEntry
import com.example.models.CalendarViewTab
import com.example.models.ConflictKind
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.ResolvedHoliday
import com.example.models.RotationPattern
import com.example.models.ShiftCalendarConflict
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgEmptyCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

@Composable
internal fun holidayTypeColors(type: HolidayType) = when (type) {
    HolidayType.NATIONAL -> StatusErrorBg to StatusErrorFg
    HolidayType.FESTIVAL -> MedicalTealContainer to OnMedicalTealContainer
    HolidayType.HOSPITAL -> StatusReadyBg to StatusReadyFg
    HolidayType.OPTIONAL -> StatusWarningBg to StatusWarningFg
    HolidayType.CUSTOM -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarWorkspaceScreen(
    state: CalendarUiState,
    canManage: Boolean,
    onTabSelected: (CalendarViewTab) -> Unit,
    onChangeYear: (Int) -> Unit,
    onChangeMonth: (Int) -> Unit,
    onSearchChanged: (String) -> Unit,
    onDeptFilterChanged: (String?) -> Unit,
    onEmpFilterChanged: (String?) -> Unit,
    onTypeFilterChanged: (HolidayType?) -> Unit,
    onAddHoliday: () -> Unit,
    onEditHoliday: (HolidayRecord) -> Unit,
    onToggleHolidayStatus: (HolidayRecord) -> Unit,
    onAddPolicy: () -> Unit,
    onEditPolicy: (WeeklyOffPolicy) -> Unit,
    onAddRotation: () -> Unit,
    onEditRotation: (RotationPattern) -> Unit,
    onAddException: () -> Unit,
    onViewHistory: (entityType: String, entityId: String, title: String) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cal_workspace_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("cal_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
                ScrollableTabRow(selectedTabIndex = state.activeTab.ordinal, edgePadding = 12.dp) {
                    CalendarViewTab.entries.forEach { tab ->
                        val label = if (tab == CalendarViewTab.CONFLICTS && state.shiftConflicts.isNotEmpty()) {
                            "${tab.label} (${state.shiftConflicts.size})"
                        } else tab.label
                        Tab(
                            selected = state.activeTab == tab,
                            onClick = { onTabSelected(tab) },
                            text = { Text(label) },
                            modifier = Modifier.testTag("cal_tab_${tab.name}"),
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("cal_workspace_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        YearMonthHeader(
                            year = state.filter.year,
                            monthName = MONTH_NAMES.getOrElse(state.selectedMonthIndex) { "January" },
                            showMonth = state.activeTab == CalendarViewTab.MONTHLY,
                            onPrev = { if (state.activeTab == CalendarViewTab.MONTHLY) onChangeMonth(-1) else onChangeYear(-1) },
                            onNext = { if (state.activeTab == CalendarViewTab.MONTHLY) onChangeMonth(1) else onChangeYear(1) },
                        )
                    }

                    // Department / Employee / Holiday Type filter strip
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.activeTab == CalendarViewTab.HOLIDAYS) {
                                OutlinedTextField(
                                    value = state.filter.searchQuery,
                                    onValueChange = onSearchChanged,
                                    label = { Text(stringResource(R.string.cal_search_holidays)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("cal_search_input"),
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = state.filter.departmentId == null && state.filter.employeeId == null,
                                    onClick = { onDeptFilterChanged(null); onEmpFilterChanged(null) },
                                    label = { Text(stringResource(R.string.cal_filter_all)) },
                                )
                                state.departments.take(6).forEach { dept ->
                                    FilterChip(
                                        selected = state.filter.departmentId == dept.id,
                                        onClick = { onDeptFilterChanged(if (state.filter.departmentId == dept.id) null else dept.id); onEmpFilterChanged(null) },
                                        label = { Text(dept.name) },
                                    )
                                }
                                state.employees.take(6).forEach { emp ->
                                    FilterChip(
                                        selected = state.filter.employeeId == emp.id,
                                        onClick = { onEmpFilterChanged(if (state.filter.employeeId == emp.id) null else emp.id); onDeptFilterChanged(null) },
                                        label = { Text(emp.employeeCode) },
                                    )
                                }
                            }
                            if (state.activeTab == CalendarViewTab.HOLIDAYS || state.activeTab == CalendarViewTab.YEARLY) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = state.filter.holidayType == null,
                                        onClick = { onTypeFilterChanged(null) },
                                        label = { Text("All Types") },
                                    )
                                    HolidayType.entries.forEach { t ->
                                        FilterChip(
                                            selected = state.filter.holidayType == t,
                                            onClick = { onTypeFilterChanged(if (state.filter.holidayType == t) null else t) },
                                            label = { Text("${t.badgeCode} · ${t.label}") },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Action bar when manager
                    if (canManage) {
                        item {
                            when (state.activeTab) {
                                CalendarViewTab.MONTHLY, CalendarViewTab.YEARLY, CalendarViewTab.HOLIDAYS ->
                                    Button(
                                        onClick = onAddHoliday,
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_add_holiday_button"),
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.cal_add_holiday_action))
                                    }
                                CalendarViewTab.WEEKLY_OFF ->
                                    Button(
                                        onClick = onAddPolicy,
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_add_policy_button"),
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.cal_add_policy_action))
                                    }
                                CalendarViewTab.ROTATIONS ->
                                    Button(
                                        onClick = onAddRotation,
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_add_rotation_button"),
                                    ) {
                                        Icon(Icons.Outlined.Loop, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.cal_add_rotation_action))
                                    }
                                CalendarViewTab.EXCEPTIONS ->
                                    Button(
                                        onClick = onAddException,
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_add_exception_button"),
                                    ) {
                                        Icon(Icons.Outlined.EventBusy, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.cal_add_exception_action))
                                    }
                                CalendarViewTab.CONFLICTS -> Unit
                            }
                        }
                    }

                    // Legend
                    if (state.activeTab == CalendarViewTab.MONTHLY || state.activeTab == CalendarViewTab.YEARLY) {
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                HolidayType.entries.forEach { t ->
                                    val (bg, fg) = holidayTypeColors(t)
                                    StatusPillCustom(label = "${t.badgeCode} ${t.label}", containerColor = bg, contentColor = fg)
                                }
                                StatusPillCustom(label = "OFF Weekly Off", containerColor = StatusVerifiedBg, contentColor = StatusVerifiedFg)
                            }
                        }
                    }

                    when (state.activeTab) {
                        CalendarViewTab.MONTHLY -> {
                            val monthDates = CalendarOffPolicy.monthDatesFor(state.filter.year, state.selectedMonthIndex)
                            items(monthDates, key = { it }) { dateIso ->
                                val dayHols = state.resolvedYearHolidays.filter { it.effectiveDateIso == dateIso }
                                val dayShifts = state.shiftAssignments.filter { it.isActive() && it.startDateIso <= dateIso && it.endDateIso >= dateIso }
                                val dayConflicts = state.shiftConflicts.filter { it.dateIso == dateIso }
                                val wd = CalendarOffPolicy.weekdayOfDate(dateIso)
                                val empOff = state.filter.employeeId?.let { eid ->
                                    val deptId = state.employees.firstOrNull { it.id == eid }?.departmentId
                                    CalendarOffPolicy.isWeeklyOffOnDate(eid, deptId, dateIso, state.weeklyOffPolicies, state.rotationPatterns, state.exceptions)
                                }
                                if (dayHols.isNotEmpty() || dayShifts.isNotEmpty() || dayConflicts.isNotEmpty() || empOff?.first == true) {
                                    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_day_$dateIso")) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("$dateIso · ${wd?.shortLabel.orEmpty()}", fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                                                if (empOff?.first == true) {
                                                    StatusPillCustom(label = "OFF", containerColor = StatusVerifiedBg, contentColor = StatusVerifiedFg)
                                                }
                                            }
                                            dayHols.forEach { rh ->
                                                val (bg, fg) = holidayTypeColors(rh.sourceHoliday.parsedType())
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    StatusPillCustom(label = rh.sourceHoliday.parsedType().badgeCode, containerColor = bg, contentColor = fg)
                                                    Text(rh.sourceHoliday.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                                }
                                            }
                                            dayShifts.take(3).forEach { s ->
                                                Text("${s.employeeCode} · ${s.shiftCode} (${s.startTimeLocal}–${s.endTimeLocal})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (dayConflicts.isNotEmpty()) {
                                                Surface(color = StatusWarningBg, shape = RoundedCornerShape(8.dp)) {
                                                    Row(modifier = Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(16.dp))
                                                        Text("${dayConflicts.size} shift conflict(s) — review required", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        CalendarViewTab.YEARLY -> {
                            val grouped = state.resolvedYearHolidays.groupBy { it.effectiveDateIso.take(7) }
                            if (grouped.isEmpty()) {
                                item { OrgEmptyCard(Icons.Outlined.CalendarMonth, stringResource(R.string.cal_empty_holidays_title), stringResource(R.string.cal_empty_holidays_desc)) }
                            } else {
                                items(grouped.entries.toList(), key = { it.key }) { (ym, list) ->
                                    val mIdx = ym.substring(5, 7).toIntOrNull()?.minus(1) ?: 0
                                    FoundationCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("${MONTH_NAMES.getOrElse(mIdx) { ym }} ${state.filter.year} (${list.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                                            list.forEach { rh ->
                                                val (bg, fg) = holidayTypeColors(rh.sourceHoliday.parsedType())
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${rh.effectiveDateIso} · ${rh.sourceHoliday.name}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                                    StatusPillCustom(label = rh.sourceHoliday.parsedType().badgeCode, containerColor = bg, contentColor = fg)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        CalendarViewTab.HOLIDAYS -> {
                            if (state.resolvedYearHolidays.isEmpty()) {
                                item { OrgEmptyCard(Icons.Outlined.CalendarMonth, stringResource(R.string.cal_empty_holidays_title), stringResource(R.string.cal_empty_holidays_desc)) }
                            } else {
                                items(state.resolvedYearHolidays, key = { "${it.sourceHoliday.id}_${it.effectiveDateIso}" }) { rh ->
                                    HolidayCard(
                                        resolved = rh,
                                        canManage = canManage,
                                        onEdit = { onEditHoliday(rh.sourceHoliday) },
                                        onToggleStatus = { onToggleHolidayStatus(rh.sourceHoliday) },
                                        onHistory = { onViewHistory("HOLIDAY", rh.sourceHoliday.id, rh.sourceHoliday.name) },
                                    )
                                }
                            }
                        }

                        CalendarViewTab.WEEKLY_OFF -> {
                            if (state.weeklyOffPolicies.isEmpty()) {
                                item { OrgEmptyCard(Icons.Outlined.EventBusy, stringResource(R.string.cal_empty_policies_title), stringResource(R.string.cal_empty_policies_desc)) }
                            } else {
                                items(state.weeklyOffPolicies, key = { it.id }) { p ->
                                    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_policy_${p.id}")) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(p.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                StatusPillCustom(label = p.parsedScope().label, containerColor = StatusReadyBg, contentColor = StatusReadyFg)
                                            }
                                            Text("Off: ${p.parsedDays().joinToString(", ") { it.label }}", style = MaterialTheme.typography.bodySmall, color = MedicalTeal, fontWeight = FontWeight.Medium)
                                            Text("Effective: ${p.effectiveFromIso} → ${p.effectiveToIso ?: "Open"}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (canManage) {
                                                    TextButton(onClick = { onEditPolicy(p) }) {
                                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Edit")
                                                    }
                                                }
                                                TextButton(onClick = { onViewHistory("POLICY", p.id, p.name) }) {
                                                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("History")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        CalendarViewTab.ROTATIONS -> {
                            if (state.rotationPatterns.isEmpty()) {
                                item { OrgEmptyCard(Icons.Outlined.Loop, stringResource(R.string.cal_empty_rotations_title), stringResource(R.string.cal_empty_rotations_desc)) }
                            } else {
                                items(state.rotationPatterns, key = { it.id }) { r ->
                                    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_rot_${r.id}")) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                StatusPillCustom(label = r.parsedCycle().label, containerColor = MedicalTealContainer, contentColor = OnMedicalTealContainer)
                                            }
                                            Text(
                                                "Slots: ${r.parsedSlots().mapIndexed { i, days -> "Slot ${i + 1}: ${days.joinToString("/") { it.shortLabel }}" }.joinToString(" | ")}",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                            Text("Effective: ${r.effectiveFromIso} → ${r.effectiveToIso ?: "Open"}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (canManage) {
                                                    TextButton(onClick = { onEditRotation(r) }) {
                                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Edit")
                                                    }
                                                }
                                                TextButton(onClick = { onViewHistory("ROTATION", r.id, r.name) }) {
                                                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("History")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        CalendarViewTab.EXCEPTIONS -> {
                            if (state.exceptions.isEmpty()) {
                                item { OrgEmptyCard(Icons.Outlined.EventBusy, stringResource(R.string.cal_empty_exceptions_title), stringResource(R.string.cal_empty_exceptions_desc)) }
                            } else {
                                items(state.exceptions, key = { it.id }) { ex ->
                                    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_exc_${ex.id}")) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("${ex.employeeName} (${ex.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Text("Date: ${ex.effectiveDateIso}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                                            Text(
                                                "Original: ${ex.parsedOriginalDays().joinToString(", ") { it.shortLabel }.ifBlank { "None" }} → Revised: ${ex.parsedRevisedDays().joinToString(", ") { it.label }}",
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                            Text("Reason: ${ex.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("Approved by: ${ex.approvedByLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        CalendarViewTab.CONFLICTS -> {
                            item {
                                Surface(color = StatusWarningBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = stringResource(R.string.cal_conflicts_readonly_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusWarningFg,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                            if (state.shiftConflicts.isEmpty()) {
                                item { OrgEmptyCard(Icons.Outlined.WarningAmber, stringResource(R.string.cal_no_conflicts_title), stringResource(R.string.cal_no_conflicts_desc)) }
                            } else {
                                items(state.shiftConflicts, key = { "${it.assignmentId}_${it.dateIso}" }) { c ->
                                    ConflictCard(c)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showHistoryDialog) {
        CalendarHistoryDialog(
            title = state.historyTitle,
            entries = state.selectedHistory,
            onDismiss = onBackClicked,
        )
    }
}

@Composable
private fun YearMonthHeader(
    year: Int,
    monthName: String,
    showMonth: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    FoundationCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrev, modifier = Modifier.testTag("cal_nav_prev")) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous")
            }
            Text(
                text = if (showMonth) "$monthName $year" else year.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NavyPrimary,
            )
            IconButton(onClick = onNext, modifier = Modifier.testTag("cal_nav_next")) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next")
            }
        }
    }
}

@Composable
private fun HolidayCard(
    resolved: ResolvedHoliday,
    canManage: Boolean,
    onEdit: () -> Unit,
    onToggleStatus: () -> Unit,
    onHistory: () -> Unit,
) {
    val h = resolved.sourceHoliday
    val (bg, fg) = holidayTypeColors(h.parsedType())
    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_holiday_${h.id}")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(h.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${resolved.effectiveDateIso} · ${h.parsedScope().label}${if (h.recurringYearly) " · Recurring Yearly" else ""}",
                        fontFamily = JetBrainsMono,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPillCustom(label = "${h.parsedType().badgeCode} · ${h.parsedType().label}", containerColor = bg, contentColor = fg)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPillCustom(
                    label = if (h.paid) "Paid" else "Unpaid",
                    containerColor = if (h.paid) StatusVerifiedBg else StatusWarningBg,
                    contentColor = if (h.paid) StatusVerifiedFg else StatusWarningFg,
                )
                StatusPillCustom(
                    label = h.parsedStatus().label,
                    containerColor = if (h.isActive()) StatusVerifiedBg else StatusErrorBg,
                    contentColor = if (h.isActive()) StatusVerifiedFg else StatusErrorFg,
                )
            }
            if (h.description.isNotBlank()) {
                Text(h.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canManage) {
                    TextButton(onClick = onEdit) { Text("Edit") }
                    TextButton(onClick = onToggleStatus) { Text(if (h.isActive()) "Deactivate" else "Activate") }
                }
                TextButton(onClick = onHistory) { Text("History") }
            }
        }
    }
}

@Composable
private fun ConflictCard(c: ShiftCalendarConflict) {
    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_conflict_${c.assignmentId}_${c.dateIso}")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${c.employeeName} (${c.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                StatusPillCustom(
                    label = c.kind.label,
                    containerColor = if (c.kind == ConflictKind.BOTH) StatusErrorBg else StatusWarningBg,
                    contentColor = if (c.kind == ConflictKind.BOTH) StatusErrorFg else StatusWarningFg,
                )
            }
            Text("${c.dateIso} · Shift ${c.shiftCode} (${c.shiftName})", fontFamily = JetBrainsMono, style = MaterialTheme.typography.bodySmall, color = NavyPrimary)
            Text(c.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CalendarHistoryDialog(
    title: String,
    entries: List<CalendarHistoryEntry>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("History: $title") },
        text = {
            if (entries.isEmpty()) {
                Text("No history entries yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(260.dp)) {
                    items(entries, key = { it.id }) { e ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(e.action, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = NavyPrimary)
                            Text("New: ${e.newSummary}", style = MaterialTheme.typography.bodySmall)
                            if (e.previousSummary.isNotBlank()) {
                                Text("Prev: ${e.previousSummary}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            e.reason?.takeIf { it.isNotBlank() }?.let {
                                Text("Reason: $it", style = MaterialTheme.typography.labelSmall)
                            }
                            Text("By ${e.actorLabel} (${e.actorRole})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
