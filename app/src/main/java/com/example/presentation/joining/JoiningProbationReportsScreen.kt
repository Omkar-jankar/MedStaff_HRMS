package com.example.presentation.joining

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.EmploymentType
import com.example.models.JoiningRecord
import com.example.models.JoiningReportFilter
import com.example.models.MonthlyJoiningProbationSummary
import com.example.models.ProbationRecord
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.org.OrgEmptyCard
import com.example.ui.theme.JetBrainsMono

@Composable
fun JoiningProbationReportsScreen(
    filteredRecords: List<JoiningRecord>,
    probationMap: Map<String, ProbationRecord>,
    monthlySummaries: List<MonthlyJoiningProbationSummary>,
    filter: JoiningReportFilter,
    onUpdateFilter: ((JoiningReportFilter) -> JoiningReportFilter) -> Unit,
    onResetFilters: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(modifier = modifier.fillMaxSize().testTag("joining_reports_screen"), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back)) }
                        Text(stringResource(R.string.jp_reports_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onResetFilters) { Text(stringResource(R.string.jp_reset_filters)) }
                }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = filter.fromDateIso,
                                onValueChange = { v -> onUpdateFilter { it.copy(fromDateIso = v) } },
                                label = { Text(stringResource(R.string.jp_from_date_label)) },
                                placeholder = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = filter.toDateIso,
                                onValueChange = { v -> onUpdateFilter { it.copy(toDateIso = v) } },
                                label = { Text(stringResource(R.string.jp_to_date_label)) },
                                placeholder = { Text("YYYY-MM-DD") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = filter.employmentType == null,
                                onClick = { onUpdateFilter { it.copy(employmentType = null) } },
                                label = { Text(stringResource(R.string.org_filter_all)) },
                            )
                            EmploymentType.entries.forEach { et ->
                                FilterChip(
                                    selected = filter.employmentType == et,
                                    onClick = { onUpdateFilter { it.copy(employmentType = if (it.employmentType == et) null else et) } },
                                    label = { Text(et.label) },
                                )
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.jp_monthly_summary_title)) }
            if (monthlySummaries.isEmpty()) {
                item { OrgEmptyCard(Icons.Outlined.Assessment, stringResource(R.string.jp_empty_title), stringResource(R.string.jp_empty_desc)) }
            } else {
                item {
                    FoundationCard {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            monthlySummaries.forEachIndexed { idx, row ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(row.yearMonth, style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono))
                                    Text(
                                        text = "J:${row.joiningsCount} • P:${row.checklistPendingCount} • E:${row.extendedCount} • C:${row.confirmedCount}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.jp_employee_wise_report_title)) }
            items(filteredRecords, key = { "rep_${it.id}" }) { jr ->
                val pr = probationMap[jr.employeeId]
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${jr.employeeName} (${jr.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Joined ${jr.joiningDateIso} • ${jr.parsedEmploymentType().label} • Checklist ${jr.checklistCompletedCount}/${jr.checklistTotalCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Probation: ${pr?.parsedStatus()?.label ?: "Not Started"} • Ext: ${pr?.extensionCount ?: 0} • Confirm: ${pr?.finalConfirmationDateIso ?: pr?.currentExpectedConfirmationDateIso ?: "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
