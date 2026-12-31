package com.example.presentation.payroll

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollReportCategory
import com.example.models.PayrollWorkflowStatus
import com.example.models.ReportFilterState
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusWarningFg
import java.time.LocalDate

@Composable
internal fun PayrollReportsTab(
    state: SalarySlipUiState,
    onSelectCategory: (PayrollReportCategory) -> Unit,
    onUpdateFilters: (ReportFilterState) -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
) {
    val report = state.activeReport
    val canExport = state.access.isAdmin || state.access.canExportReports
    val periodCodes = remember(state.periods, state.runs) {
        (state.periods.map { it.periodCode } + state.runs.map { it.periodCode }).filter { it.isNotBlank() }.distinct().sortedDescending()
    }
    val financialYears = remember(periodCodes) {
        periodCodes.map { SalarySlipFormatter.financialYearForPeriodCode(it) }.filter { it.isNotBlank() }.distinct().sortedDescending()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("payroll_reports_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Payroll Reports (15 Official / Draft Reports)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PayrollReportCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = state.selectedReportCategory == cat,
                                onClick = { onSelectCategory(cat) },
                                modifier = Modifier.testTag("p22_report_chip_${cat.name.lowercase()}"),
                                label = { Text(cat.label) },
                            )
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = state.reportFilters.periodCode.isBlank(), onClick = { onUpdateFilters(state.reportFilters.copy(periodCode = "")) }, label = { Text("All Periods") })
                        periodCodes.forEach { pc ->
                            FilterChip(selected = state.reportFilters.periodCode == pc, onClick = { onUpdateFilters(state.reportFilters.copy(periodCode = pc)) }, label = { Text(pc) })
                        }
                    }
                    if (financialYears.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = state.reportFilters.financialYear.isBlank(), onClick = { onUpdateFilters(state.reportFilters.copy(financialYear = "")) }, label = { Text("All FY") })
                            financialYears.forEach { fy ->
                                FilterChip(selected = state.reportFilters.financialYear == fy, onClick = { onUpdateFilters(state.reportFilters.copy(financialYear = fy)) }, label = { Text("FY $fy") })
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Include Draft/Preview runs (labeled clearly)", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = state.reportFilters.includeDraftPreview, onCheckedChange = { onUpdateFilters(state.reportFilters.copy(includeDraftPreview = it)) })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onExportPdf,
                            enabled = canExport && report != null,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("p22_export_pdf_button"),
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
                            Text(" PDF")
                        }
                        OutlinedButton(
                            onClick = onExportCsv,
                            enabled = canExport && report != null,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("p22_export_csv_button"),
                        ) {
                            Icon(Icons.Outlined.TableChart, contentDescription = null)
                            Text(" CSV")
                        }
                    }
                }
            }
        }

        if (report != null) {
            item {
                FoundationCard {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(report.title, fontWeight = FontWeight.Bold, color = if (report.isOfficialFinalized) NavyPrimary else StatusErrorFg)
                        Text("Filters: ${report.filtersSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            report.summaryTotals.forEach { (k, v) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(v, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            if (report.rows.isEmpty()) {
                item { Text("No records match the selected filters.", style = MaterialTheme.typography.bodySmall) }
            }
            items(report.rows) { row ->
                FoundationCard {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.cols.forEachIndexed { idx, value ->
                            val hdr = report.headers.getOrElse(idx) { "Col ${idx + 1}" }
                            SlipMetricRow(hdr, value, bold = idx == row.cols.lastIndex)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PaymentHistoryTab(
    state: SalarySlipUiState,
    onUpdatePaymentStatus: (PayrollEmployeeRecord, PayrollWorkflowStatus, String, String, String) -> Unit,
) {
    var editing by remember { mutableStateOf<PayrollEmployeeRecord?>(null) }
    var targetStatus by remember { mutableStateOf(PayrollWorkflowStatus.PAID) }
    var paidAmt by remember { mutableStateOf("") }
    var paidDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var remarks by remember { mutableStateOf("") }

    val allRecords = remember(state.allRunRecordsByRun) {
        state.allRunRecordsByRun.values.flatten()
            .filter { SalarySlipFormatter.isRecordFinalizedForSlip(it) }
            .sortedWith(compareByDescending<PayrollEmployeeRecord> { it.periodCode }.thenBy { it.employeeName })
    }
    val canUpdate = state.access.isAdmin || state.access.canUpdatePayments

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("payroll_payment_history_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Salary Payment History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.slip_bank_transfer_notice), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                }
            }
        }
        if (allRecords.isEmpty()) {
            item { Text("No finalized payroll payment records yet.", style = MaterialTheme.typography.bodySmall) }
        }
        items(allRecords, key = { it.id }) { rec ->
            FoundationCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${rec.employeeName} (${rec.periodCode})", fontWeight = FontWeight.Bold)
                        PayStatusChip(rec.onHold, rec.paymentStatus)
                    }
                    SlipMetricRow("Net Salary", SalarySlipFormatter.formatInrIndian(rec.netSalary, rec.currency), bold = true)
                    SlipMetricRow("Paid Amount", SalarySlipFormatter.formatInrIndian(rec.paidAmount, rec.currency))
                    rec.paidDateIso?.let { SlipMetricRow("Payment Date", it) }
                    rec.holdReason?.let { Text("Active Hold: $it", style = MaterialTheme.typography.bodySmall, color = StatusErrorFg) }
                    if (canUpdate) {
                        OutlinedButton(
                            onClick = {
                                editing = rec
                                targetStatus = if (rec.onHold) PayrollWorkflowStatus.PAYMENT_PENDING else PayrollWorkflowStatus.PAID
                                paidAmt = rec.netSalary
                                paidDate = LocalDate.now().toString()
                                remarks = ""
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Update Payment Status") }
                    }
                }
            }
        }
    }

    editing?.let { rec ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Update Payment Status") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${rec.employeeName} • Net ${SalarySlipFormatter.formatInrIndian(rec.netSalary, rec.currency)}", style = MaterialTheme.typography.bodySmall)
                    if (rec.onHold) {
                        Text("Active salary hold exists — PAID is blocked until hold is released.", color = StatusErrorFg, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(PayrollWorkflowStatus.PAYMENT_PENDING, PayrollWorkflowStatus.PARTIALLY_PAID, PayrollWorkflowStatus.PAID).forEach { st ->
                            FilterChip(
                                selected = targetStatus == st,
                                onClick = { targetStatus = st },
                                enabled = !(st == PayrollWorkflowStatus.PAID && rec.onHold),
                                label = { Text(st.name) },
                            )
                        }
                    }
                    OutlinedTextField(value = paidAmt, onValueChange = { paidAmt = it }, label = { Text("Paid Amount") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = paidDate, onValueChange = { paidDate = it }, label = { Text("Payment Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Reference / Remarks") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val r = rec
                        editing = null
                        onUpdatePaymentStatus(r, targetStatus, paidAmt, paidDate, remarks)
                    },
                    enabled = !(targetStatus == PayrollWorkflowStatus.PAID && rec.onHold),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}
