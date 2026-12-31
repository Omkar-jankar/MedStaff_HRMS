package com.example.presentation.payroll

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import com.example.models.AdminSalarySlipTab
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollReportCategory
import com.example.models.PayrollWorkflowStatus
import com.example.models.ReportFilterState
import com.example.models.SalarySlipConfigFormInput
import com.example.models.SalarySlipConstants
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusWarningFg
import java.util.Locale

@Composable
fun AdminSalarySlipScreen(
    state: SalarySlipUiState,
    onSelectTab: (AdminSalarySlipTab) -> Unit,
    onSelectRun: (String) -> Unit,
    onUpdateSearch: (String) -> Unit,
    onUpdateDeptFilter: (String) -> Unit,
    onUpdateDesigFilter: (String) -> Unit,
    onUpdatePaymentFilter: (String) -> Unit,
    onGenerateSlip: (PayrollEmployeeRecord, Boolean, String) -> Unit,
    onBulkGenerate: () -> Unit,
    onDismissBulkResult: () -> Unit,
    onOpenHistory: (String) -> Unit,
    onCloseHistory: () -> Unit,
    onSelectReportCategory: (PayrollReportCategory) -> Unit,
    onUpdateReportFilters: (ReportFilterState) -> Unit,
    onExportReportCsv: () -> Unit,
    onExportReportPdf: () -> Unit,
    onUpdatePaymentStatus: (PayrollEmployeeRecord, PayrollWorkflowStatus, String, String, String) -> Unit,
    onUpdateConfigForm: (SalarySlipConfigFormInput) -> Unit,
    onSaveConfig: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackClicked() }
    var confirmBulk by remember { mutableStateOf(false) }
    var newVersionTarget by remember { mutableStateOf<PayrollEmployeeRecord?>(null) }
    var newVersionReason by remember { mutableStateOf("") }

    val finalizedRuns = state.runs.filter { SalarySlipFormatter.isRunFinalizedForSlip(it) }
    val selectedRun = state.runs.firstOrNull { it.id == state.selectedRunId }
    val isSelectedFinalized = SalarySlipFormatter.isRunFinalizedForSlip(selectedRun)
    val deptsById = remember(state.departments) { state.departments.associateBy { it.id } }
    val desigsById = remember(state.designations) { state.designations.associateBy { it.id } }
    val q = state.searchQuery.trim().lowercase(Locale.US)
    val filteredEmployees = state.runEmployees.filter { r ->
        (q.isEmpty() || r.employeeName.lowercase(Locale.US).contains(q) || r.employeeCode.lowercase(Locale.US).contains(q)) &&
            (state.selectedDeptFilter.isBlank() || r.departmentId == state.selectedDeptFilter) &&
            (state.selectedDesigFilter.isBlank() || r.designationId == state.selectedDesigFilter) &&
            (state.selectedPaymentFilter.isBlank() ||
                (state.selectedPaymentFilter == "ON_HOLD" && r.onHold) ||
                (state.selectedPaymentFilter != "ON_HOLD" && r.paymentStatus == state.selectedPaymentFilter))
    }

    Box(
        modifier = modifier.fillMaxSize().testTag("salary_slip_admin_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 720.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.testTag("salary_slip_admin_back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.slip_admin_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("QR: ${SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS} | Remote PDF: ${SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                }
            }
            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MedicalTeal)
                state.progressText?.let { Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            }
            ScrollableTabRow(selectedTabIndex = state.adminTab.ordinal, edgePadding = 12.dp) {
                AdminSalarySlipTab.entries.forEach { tab ->
                    Tab(
                        selected = state.adminTab == tab,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("slip_admin_tab_${tab.name.lowercase()}"),
                        text = { Text(tab.label, maxLines = 1) },
                    )
                }
            }
            when (state.adminTab) {
                AdminSalarySlipTab.SALARY_SLIPS -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        FoundationCard {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Select Payroll Run (Finalized Only for Official Slips)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.runs.forEach { run ->
                                        val fin = SalarySlipFormatter.isRunFinalizedForSlip(run)
                                        FilterChip(
                                            selected = state.selectedRunId == run.id,
                                            onClick = { onSelectRun(run.id) },
                                            label = { Text("${run.periodCode} v${run.version}${if (fin) " ✓" else " (Draft)"}") },
                                        )
                                    }
                                }
                                if (finalizedRuns.isEmpty()) {
                                    Text("No finalized payroll runs yet. Finalize a run in Phase 21 Payroll Management first.", style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                                }
                                OutlinedTextField(
                                    value = state.searchQuery,
                                    onValueChange = onUpdateSearch,
                                    label = { Text("Search employee name or code") },
                                    modifier = Modifier.fillMaxWidth().testTag("slip_admin_search"),
                                )
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(selected = state.selectedPaymentFilter.isBlank(), onClick = { onUpdatePaymentFilter("") }, label = { Text("All Status") })
                                    listOf("PAYMENT_PENDING", "PARTIALLY_PAID", "PAID", "ON_HOLD").forEach { st ->
                                        FilterChip(selected = state.selectedPaymentFilter == st, onClick = { onUpdatePaymentFilter(st) }, label = { Text(st) })
                                    }
                                }
                                if (state.departments.isNotEmpty()) {
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(selected = state.selectedDeptFilter.isBlank(), onClick = { onUpdateDeptFilter("") }, label = { Text("All Depts") })
                                        state.departments.forEach { d ->
                                            FilterChip(selected = state.selectedDeptFilter == d.id, onClick = { onUpdateDeptFilter(d.id) }, label = { Text(d.name) })
                                        }
                                    }
                                }
                                if (state.designations.isNotEmpty()) {
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterChip(selected = state.selectedDesigFilter.isBlank(), onClick = { onUpdateDesigFilter("") }, label = { Text("All Desig") })
                                        state.designations.forEach { d ->
                                            FilterChip(selected = state.selectedDesigFilter == d.id, onClick = { onUpdateDesigFilter(d.id) }, label = { Text(d.name) })
                                        }
                                    }
                                }
                                Button(
                                    onClick = { confirmBulk = true },
                                    enabled = isSelectedFinalized && (state.access.isAdmin || state.access.canGenerateSlips) && filteredEmployees.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("slip_admin_bulk_generate_button"),
                                ) {
                                    Icon(Icons.Outlined.LibraryBooks, contentDescription = null)
                                    Text("  Bulk Generate Finalized Slips")
                                }
                            }
                        }
                    }
                    items(filteredEmployees, key = { it.id }) { rec ->
                        val issued = state.allSlips.filter { it.employeePayrollId == rec.id }.maxByOrNull { it.version }
                        val deptName = deptsById[rec.departmentId]?.name ?: rec.departmentId.ifBlank { "—" }
                        val desigName = desigsById[rec.designationId]?.name ?: rec.designationId.ifBlank { "—" }
                        FoundationCard {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${rec.employeeName} (${rec.employeeCode})", fontWeight = FontWeight.Bold)
                                        Text("$deptName • $desigName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    PayStatusChip(rec.onHold, rec.paymentStatus)
                                }
                                SlipMetricRow("Gross / Net", "${SalarySlipFormatter.formatInrIndian(rec.grossSalary, rec.currency)} / ${SalarySlipFormatter.formatInrIndian(rec.netSalary, rec.currency)}", bold = true)
                                if (issued != null) {
                                    Text("Issued: ${issued.slipNumber} (v${issued.version}) • ${issued.generatedDateIso} • ${issued.pdfStorageStatus}", style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                                } else {
                                    Text(if (isSelectedFinalized) "Not yet issued" else "Draft run — cannot issue official slip", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onGenerateSlip(rec, false, "") },
                                        enabled = isSelectedFinalized && (state.access.isAdmin || state.access.canGenerateSlips || (issued != null && state.access.canViewSlips)),
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) {
                                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
                                        Text(if (issued == null) " Generate" else " Preview")
                                    }
                                    if (issued != null) {
                                        OutlinedButton(
                                            onClick = { onOpenHistory(issued.id) },
                                            modifier = Modifier.height(48.dp),
                                        ) {
                                            Icon(Icons.Outlined.History, contentDescription = "History")
                                        }
                                        if (state.access.isAdmin || state.access.canGenerateSlips) {
                                            OutlinedButton(
                                                onClick = { newVersionTarget = rec; newVersionReason = "" },
                                                modifier = Modifier.height(48.dp),
                                            ) { Text("v${issued.version + 1}") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AdminSalarySlipTab.REPORTS -> PayrollReportsTab(
                    state = state,
                    onSelectCategory = onSelectReportCategory,
                    onUpdateFilters = onUpdateReportFilters,
                    onExportCsv = onExportReportCsv,
                    onExportPdf = onExportReportPdf,
                )

                AdminSalarySlipTab.PAYMENTS -> PaymentHistoryTab(
                    state = state,
                    onUpdatePaymentStatus = onUpdatePaymentStatus,
                )

                AdminSalarySlipTab.CONFIG -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        FoundationCard {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Salary Slip Numbering & PDF Settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(stringResource(R.string.slip_qr_not_configured_notice), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                                OutlinedTextField(
                                    value = state.configForm.numberingPrefix,
                                    onValueChange = { onUpdateConfigForm(state.configForm.copy(numberingPrefix = it)) },
                                    label = { Text("Slip Number Prefix (no hardcoded hospital name)") },
                                    modifier = Modifier.fillMaxWidth().testTag("slip_config_prefix_input"),
                                )
                                Text("Next Sequence: ${state.config.nextSequenceNumber}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ConfigSwitch("Include Payroll Period in Number", state.configForm.includePeriodInNumber) {
                                    onUpdateConfigForm(state.configForm.copy(includePeriodInNumber = it))
                                }
                                ConfigSwitch("Include Employee Code in Number", state.configForm.includeEmployeeCodeInNumber) {
                                    onUpdateConfigForm(state.configForm.copy(includeEmployeeCodeInNumber = it))
                                }
                                ConfigSwitch("Include Optional Local-Reference QR", state.configForm.enableVerificationQr) {
                                    onUpdateConfigForm(state.configForm.copy(enableVerificationQr = it))
                                }
                                ConfigSwitch("Show Hospital Logo (if available locally)", state.configForm.showHospitalLogoIfAvailable) {
                                    onUpdateConfigForm(state.configForm.copy(showHospitalLogoIfAvailable = it))
                                }
                                ConfigSwitch("Show Official Contact Info", state.configForm.showHospitalContact) {
                                    onUpdateConfigForm(state.configForm.copy(showHospitalContact = it))
                                }
                                ConfigSwitch("Show Hospital Registration Info", state.configForm.showHospitalRegistration) {
                                    onUpdateConfigForm(state.configForm.copy(showHospitalRegistration = it))
                                }
                                OutlinedTextField(
                                    value = state.configForm.confidentialityNotice,
                                    onValueChange = { onUpdateConfigForm(state.configForm.copy(confidentialityNotice = it)) },
                                    label = { Text("Confidentiality Notice") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = onSaveConfig,
                                    enabled = state.access.isAdmin,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("slip_save_config_button"),
                                ) { Text("Save Salary Slip Configuration") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmBulk) {
        AlertDialog(
            onDismissRequest = { confirmBulk = false },
            title = { Text("Confirm Bulk Salary Slip Generation") },
            text = { Text("Generate salary slips for ${filteredEmployees.size} employees in ${selectedRun?.periodCode ?: "selected run"}? Existing slips will be skipped without duplicate numbers.") },
            confirmButton = {
                Button(onClick = { confirmBulk = false; onBulkGenerate() }, modifier = Modifier.testTag("slip_confirm_bulk_button")) {
                    Text("Generate")
                }
            },
            dismissButton = { TextButton(onClick = { confirmBulk = false }) { Text("Cancel") } },
        )
    }

    state.bulkResult?.let { res ->
        AlertDialog(
            onDismissRequest = onDismissBulkResult,
            title = { Text("Bulk Generation Report") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Generated: ${res.succeededCount}")
                    Text("Skipped (already issued): ${res.skippedExistingCount}")
                    Text("Failed: ${res.failedItems.size}", color = if (res.failedItems.isNotEmpty()) StatusErrorFg else NavyPrimary)
                    res.failedItems.take(10).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = StatusErrorFg) }
                }
            },
            confirmButton = { TextButton(onClick = onDismissBulkResult) { Text("Close") } },
        )
    }

    newVersionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { newVersionTarget = null },
            title = { Text("Issue New Salary Slip Version") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Issuing a new version preserves the previous issued slip in immutable history. Finalized payroll amounts are NOT altered.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = newVersionReason,
                        onValueChange = { newVersionReason = it },
                        label = { Text("Reason (min 5 chars)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val r = newVersionReason
                        newVersionTarget = null
                        onGenerateSlip(target, true, r)
                    },
                    enabled = newVersionReason.trim().length >= 5,
                ) { Text("Issue Version") }
            },
            dismissButton = { TextButton(onClick = { newVersionTarget = null }) { Text("Cancel") } },
        )
    }

    if (state.selectedHistorySlipId.isNotBlank()) {
        AlertDialog(
            onDismissRequest = onCloseHistory,
            title = { Text("Immutable Slip History") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.selectedSlipHistory.isEmpty()) Text("No history entries yet.", style = MaterialTheme.typography.bodySmall)
                    state.selectedSlipHistory.forEach { h ->
                        Column {
                            Text("${h.action} • v${h.version} (${h.slipNumber})", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text("By ${h.actorLabel} | Storage: ${h.storageStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (h.note.isNotBlank()) Text(h.note, style = MaterialTheme.typography.labelSmall)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = onCloseHistory) { Text("Close") } },
        )
    }
}

@Composable
private fun ConfigSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
