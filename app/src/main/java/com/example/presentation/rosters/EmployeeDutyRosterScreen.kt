package com.example.presentation.rosters

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.DutyRosterPolicy
import com.example.models.DutyRosterEntry
import com.example.models.EmployeeDutyRosterSummary
import com.example.models.HolidayRecord
import com.example.models.ResolvedHoliday
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgEmptyCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

/**
 * Strictly read-only Employee "My Duty Roster" screen.
 * Displays ONLY published duty roster entries belonging to the logged-in employee.
 * Zero create, edit, cancel, publish, or shift-modification controls exist here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeDutyRosterScreen(
    summary: EmployeeDutyRosterSummary,
    holidays: List<ResolvedHoliday>,
    todayIso: String,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var tabIdx by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.dr_emp_tab_today),
        stringResource(R.string.dr_emp_tab_upcoming),
        stringResource(R.string.dr_emp_tab_weekly),
        stringResource(R.string.dr_emp_tab_monthly),
        stringResource(R.string.dr_emp_tab_history),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dr_emp_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("dr_emp_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.fillMaxSize().widthIn(max = 640.dp)) {
                ScrollableTabRow(selectedTabIndex = tabIdx, edgePadding = 12.dp) {
                    tabs.forEachIndexed { i, title ->
                        Tab(
                            selected = tabIdx == i,
                            onClick = { tabIdx = i },
                            text = { Text(title) },
                            modifier = Modifier.testTag("dr_emp_tab_$i"),
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("dr_emp_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.dr_emp_readonly_note, todayIso),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when (tabIdx) {
                        0 -> renderEmployeeDuties(summary.todayDuties, "No Duty Scheduled Today", "Published duties assigned for today will appear here.")
                        1 -> renderEmployeeDuties(summary.upcomingDuties, "No Upcoming Duties", "Future duties from published rosters will appear here.")
                        2 -> renderEmployeeDuties(summary.weeklyDuties, "No Weekly Duties", "No published duties scheduled for the next 7 days.")
                        3 -> {
                            renderEmployeeDuties(summary.monthlyDuties, "No Monthly Duties", "No published duties found for this month.")
                            if (holidays.isNotEmpty()) {
                                item {
                                    Text(
                                        stringResource(R.string.dr_holiday_indicators),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NavyPrimary,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                }
                                items(holidays.filter { it.effectiveDateIso.startsWith(todayIso.take(7)) }, key = { "${it.sourceHoliday.id}_${it.effectiveDateIso}" }) { rh ->
                                    FoundationCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(rh.sourceHoliday.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(rh.effectiveDateIso, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            StatusPillCustom(rh.sourceHoliday.parsedType().badgeCode, StatusReadyBg, StatusReadyFg)
                                        }
                                    }
                                }
                            }
                        }
                        4 -> if (summary.publishedHistory.isEmpty()) {
                            item { OrgEmptyCard(Icons.Outlined.History, "No Published Rosters", "Published monthly duty roster history will appear here.") }
                        } else {
                            items(summary.publishedHistory, key = { it.id }) { r ->
                                FoundationCard(modifier = Modifier.fillMaxWidth().testTag("dr_emp_hist_${r.id}")) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            StatusPillCustom("Rev ${r.revision}", StatusVerifiedBg, StatusVerifiedFg)
                                        }
                                        Text("${DutyRosterPolicy.monthDisplayName(r.rosterMonth)} ${r.rosterYear} · ${r.departmentName}", style = MaterialTheme.typography.bodySmall, color = MedicalTeal)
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

private fun androidx.compose.foundation.lazy.LazyListScope.renderEmployeeDuties(
    duties: List<DutyRosterEntry>,
    emptyTitle: String,
    emptyBody: String,
) {
    if (duties.isEmpty()) {
        item { OrgEmptyCard(Icons.Outlined.CalendarMonth, emptyTitle, emptyBody) }
    } else {
        items(duties, key = { it.id }) { e ->
            FoundationCard(modifier = Modifier.fillMaxWidth().testTag("dr_emp_entry_${e.id}")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${e.dutyDateIso} · ${e.shiftCode}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = NavyPrimary)
                        StatusPillCustom(
                            label = if (e.overnight) "Overnight" else e.shiftType.take(3),
                            containerColor = if (e.hasConflict()) StatusWarningBg else StatusVerifiedBg,
                            contentColor = if (e.hasConflict()) StatusWarningFg else StatusVerifiedFg,
                        )
                    }
                    Text("${e.shiftName} · ${DutyRosterPolicy.dutyTimeWindowLabel(e)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Break: ${e.breakDurationMinutes} min · Leave: ${e.leaveAvailability}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (e.hasConflict() && !e.conflictDetails.isNullOrBlank()) {
                        Text("Calendar Note: ${e.conflictDetails}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                    }
                }
            }
        }
    }
}
