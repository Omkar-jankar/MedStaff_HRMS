package com.example.presentation.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.models.EmployeeCalendarSummary
import com.example.models.ResolvedHoliday
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgEmptyCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg

/**
 * Strictly read-only Employee Holiday & Weekly Off view.
 * No create, edit, cancel, or delete controls exist here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeCalendarScreen(
    summary: EmployeeCalendarSummary,
    todayIso: String,
    year: Int,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var tabIdx by remember { mutableIntStateOf(0) }
    var detailHoliday by remember { mutableStateOf<ResolvedHoliday?>(null) }
    val tabs = listOf(
        stringResource(R.string.cal_emp_tab_upcoming),
        stringResource(R.string.cal_emp_tab_year, year),
        stringResource(R.string.cal_emp_tab_weekly_off),
        stringResource(R.string.cal_emp_tab_history),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cal_emp_calendar_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("cal_emp_back_button")) {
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
                            modifier = Modifier.testTag("cal_emp_tab_$i"),
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("cal_emp_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            text = stringResource(R.string.cal_emp_readonly_note, todayIso),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when (tabIdx) {
                        0 -> if (summary.upcomingHolidays.isEmpty()) {
                            item { OrgEmptyCard(Icons.Outlined.CalendarMonth, "No Upcoming Holidays", "Holidays applicable to you will appear here.") }
                        } else {
                            items(summary.upcomingHolidays, key = { "${it.sourceHoliday.id}_${it.effectiveDateIso}" }) { rh ->
                                EmployeeHolidayRow(rh, onClick = { detailHoliday = rh })
                            }
                        }
                        1 -> if (summary.yearHolidays.isEmpty()) {
                            item { OrgEmptyCard(Icons.Outlined.CalendarMonth, "No Holidays for $year", "Holidays applicable to you will appear here.") }
                        } else {
                            items(summary.yearHolidays, key = { "${it.sourceHoliday.id}_${it.effectiveDateIso}" }) { rh ->
                                EmployeeHolidayRow(rh, onClick = { detailHoliday = rh })
                            }
                        }
                        2 -> {
                            item {
                                FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_emp_weekly_off_card")) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("My Active Weekly Off", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        if (summary.activeWeeklyOffDays.isEmpty()) {
                                            Text("No weekly-off policy configured yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                summary.activeWeeklyOffDays.forEach { d ->
                                                    StatusPillCustom(label = d.label, containerColor = StatusVerifiedBg, contentColor = StatusVerifiedFg)
                                                }
                                            }
                                            Text("Source: ${summary.weeklyOffSourceLabel}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                                        }
                                    }
                                }
                            }
                            items(summary.activeRotations, key = { it.id }) { r ->
                                FoundationCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Rotation: ${r.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Cycle: ${r.parsedCycle().label} · From ${r.effectiveFromIso}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        3 -> if (summary.exceptionHistory.isEmpty()) {
                            item { OrgEmptyCard(Icons.Outlined.EventBusy, "No Weekly-Off History", "Temporary weekly-off changes approved by Admin/HR will appear here.") }
                        } else {
                            items(summary.exceptionHistory, key = { it.id }) { ex ->
                                FoundationCard(modifier = Modifier.fillMaxWidth().testTag("cal_emp_hist_${ex.id}")) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(ex.effectiveDateIso, fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold, color = NavyPrimary)
                                        Text(
                                            "Original: ${ex.parsedOriginalDays().joinToString(", ") { it.shortLabel }.ifBlank { "None" }} → Revised: ${ex.parsedRevisedDays().joinToString(", ") { it.label }}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text("Reason: ${ex.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    detailHoliday?.let { rh ->
        val h = rh.sourceHoliday
        AlertDialog(
            onDismissRequest = { detailHoliday = null },
            title = { Text(h.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Date: ${rh.effectiveDateIso}", fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium)
                    Text("Type: ${h.parsedType().label} · ${if (h.paid) "Paid" else "Unpaid"}")
                    Text("Scope: ${h.parsedScope().label}")
                    if (h.recurringYearly) Text("Repeats annually")
                    if (h.description.isNotBlank()) Text(h.description, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { detailHoliday = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun EmployeeHolidayRow(rh: ResolvedHoliday, onClick: () -> Unit) {
    val h = rh.sourceHoliday
    val (bg, fg) = holidayTypeColors(h.parsedType())
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("cal_emp_hol_${h.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(h.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("${rh.effectiveDateIso} · ${if (h.paid) "Paid" else "Unpaid"}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusPillCustom(label = h.parsedType().badgeCode, containerColor = bg, contentColor = fg)
        }
    }
}
