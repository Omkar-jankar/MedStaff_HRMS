package com.example.presentation.overtime

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.example.domain.usecase.OvertimeManagementPolicy
import com.example.models.OvertimeApplication
import com.example.models.OvertimeApprovalMode
import com.example.models.OvertimeAssignmentFormInput
import com.example.models.OvertimeCalculationMethod
import com.example.models.OvertimeCategory
import com.example.models.OvertimeDashboardFilter
import com.example.models.OvertimeHospitalConfig
import com.example.models.OvertimePolicyFormInput
import com.example.models.OvertimeRateFormInput
import com.example.models.OvertimeReportType
import com.example.models.OvertimeRequestStatus
import com.example.models.OvertimeWorkspaceTab
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminOvertimeDashboardScreen(
    state: OvertimeUiState,
    isAdmin: Boolean,
    onSelectTab: (OvertimeWorkspaceTab) -> Unit,
    onUpdateFilter: ((OvertimeDashboardFilter) -> OvertimeDashboardFilter) -> Unit,
    onSelectReportType: (OvertimeReportType) -> Unit,
    onUpdatePolicyForm: ((OvertimePolicyFormInput) -> OvertimePolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
    onUpdateRateForm: ((OvertimeRateFormInput) -> OvertimeRateFormInput) -> Unit,
    onSaveRate: () -> Unit,
    onUpdateAssignForm: ((OvertimeAssignmentFormInput) -> OvertimeAssignmentFormInput) -> Unit,
    onAssignBulk: () -> Unit,
    onHrVerify: (OvertimeApplication, String) -> Unit,
    onAdminApprove: (OvertimeApplication, String) -> Unit,
    onReject: (OvertimeApplication, String) -> Unit,
    onCancel: (OvertimeApplication, String) -> Unit,
    onOpenHistory: (OvertimeApplication) -> Unit,
    onDismissHistory: () -> Unit,
    onSaveConfig: (OvertimeHospitalConfig) -> Unit,
    onExportCsv: () -> Unit,
    onDismissCsv: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var actionDialog by remember { mutableStateOf<Pair<OvertimeApplication, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ot_admin_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("ot_admin_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyPrimary, titleContentColor = PureWhite, navigationIconContentColor = PureWhite),
            )
        },
        modifier = Modifier.testTag("ot_admin_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = state.workspaceTab.ordinal, edgePadding = 8.dp) {
                OvertimeWorkspaceTab.entries.forEach { tab ->
                    Tab(
                        selected = state.workspaceTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("ot_admin_tab_${tab.name.lowercase()}"),
                    )
                }
            }
            when (state.workspaceTab) {
                OvertimeWorkspaceTab.REQUESTS -> AdminOtRequestsTab(
                    state = state,
                    isAdmin = isAdmin,
                    onUpdateFilter = onUpdateFilter,
                    onAction = { req, kind -> actionDialog = req to kind },
                    onOpenHistory = onOpenHistory,
                )
                OvertimeWorkspaceTab.ASSIGN -> AdminOtAssignTab(state, onUpdateAssignForm, onAssignBulk)
                OvertimeWorkspaceTab.POLICIES -> AdminOtPoliciesTab(state, onUpdatePolicyForm, onSavePolicy)
                OvertimeWorkspaceTab.RATES -> AdminOtRatesTab(state, onUpdateRateForm, onSaveRate)
                OvertimeWorkspaceTab.REPORTS -> AdminOtReportsTab(state, onSelectReportType, onExportCsv)
                OvertimeWorkspaceTab.SETTINGS -> AdminOtSettingsTab(state, isAdmin, onSaveConfig)
            }
        }
    }

    actionDialog?.let { (req, kind) ->
        var remarks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { actionDialog = null },
            title = { Text("$kind — ${req.employeeName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${req.otDate} • ${req.otCategory} • ${OvertimeManagementPolicy.formatMinutes(req.billableMinutes)} billable", style = MaterialTheme.typography.bodySmall)
                    Text("Evidence: ${req.evidenceStatus}", style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                    OutlinedTextField(
                        value = remarks,
                        onValueChange = { remarks = it },
                        label = { Text(stringResource(R.string.ot_remarks_label)) },
                        modifier = Modifier.fillMaxWidth().testTag("ot_admin_dialog_remarks"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (kind) {
                            "VERIFY" -> onHrVerify(req, remarks)
                            "APPROVE" -> onAdminApprove(req, remarks)
                            "REJECT" -> onReject(req, remarks)
                            "CANCEL" -> onCancel(req, remarks)
                        }
                        actionDialog = null
                    },
                    modifier = Modifier.testTag("ot_admin_dialog_confirm"),
                ) { Text(stringResource(R.string.stf_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { actionDialog = null }) { Text(stringResource(R.string.stf_cancel)) }
            },
        )
    }

    state.historyDialogRequest?.let { req ->
        AlertDialog(
            onDismissRequest = onDismissHistory,
            title = { Text("${stringResource(R.string.ot_history_title)} — ${req.employeeCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.selectedRequestHistory.isEmpty()) {
                        Text(stringResource(R.string.ot_empty_requests), style = MaterialTheme.typography.bodySmall)
                    } else {
                        state.selectedRequestHistory.forEach { h ->
                            Text("• ${h.action}: ${h.newStatus} (${h.actorLabel}) — ${h.remarks}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismissHistory) { Text(stringResource(R.string.stf_confirm)) } },
        )
    }

    state.exportCsvPreview?.let { csv ->
        AlertDialog(
            onDismissRequest = onDismissCsv,
            title = { Text(stringResource(R.string.acr_export_csv)) },
            text = { Text(csv.take(1600), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = onDismissCsv) { Text(stringResource(R.string.stf_confirm)) } },
        )
    }
}

@Composable
private fun AdminOtRequestsTab(
    state: OvertimeUiState,
    isAdmin: Boolean,
    onUpdateFilter: ((OvertimeDashboardFilter) -> OvertimeDashboardFilter) -> Unit,
    onAction: (OvertimeApplication, String) -> Unit,
    onOpenHistory: (OvertimeApplication) -> Unit,
) {
    val m = state.metrics
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FoundationCard {
                Text(stringResource(R.string.ot_spark_notice), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { OtStatCard(Modifier, stringResource(R.string.ot_kpi_total), m.totalRequests.toString()) }
                item { OtStatCard(Modifier, stringResource(R.string.lv_kpi_pending_hr), m.pendingHrVerification.toString()) }
                item { OtStatCard(Modifier, stringResource(R.string.lv_kpi_pending_admin), m.pendingAdminApproval.toString()) }
                item { OtStatCard(Modifier, stringResource(R.string.ot_kpi_approved_hours), OvertimeManagementPolicy.formatMinutesLong(m.approvedMinutes)) }
                item { OtStatCard(Modifier, stringResource(R.string.lv_rejected), m.rejectedRequests.toString()) }
                item {
                    OtStatCard(
                        Modifier,
                        stringResource(R.string.ot_kpi_monthly_cost),
                        if (state.access.canViewAmounts) OvertimeManagementPolicy.formatPaise(m.monthlyCostPaise, state.config.currencyCode) else "LOCKED",
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = state.filter.searchQuery,
                onValueChange = { q -> onUpdateFilter { it.copy(searchQuery = q) } },
                label = { Text(stringResource(R.string.ot_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ot_admin_search_input"),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = state.filter.status == null, onClick = { onUpdateFilter { it.copy(status = null) } }, label = { Text("All") })
                }
                items(OvertimeRequestStatus.entries) { st ->
                    FilterChip(selected = state.filter.status == st, onClick = { onUpdateFilter { it.copy(status = st) } }, label = { Text(st.label) })
                }
            }
        }
        if (state.filteredRequests.isEmpty()) {
            item { Text(stringResource(R.string.ot_empty_requests), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(state.filteredRequests, key = { it.id }) { req ->
                val st = req.parsedStatus()
                val (bg, fg) = when (st) {
                    OvertimeRequestStatus.APPROVED, OvertimeRequestStatus.COMPLETED -> StatusVerifiedBg to StatusVerifiedFg
                    OvertimeRequestStatus.REJECTED, OvertimeRequestStatus.CANCELLED -> StatusErrorBg to StatusErrorFg
                    else -> StatusWarningBg to StatusWarningFg
                }
                FoundationCard(modifier = Modifier.testTag("ot_admin_req_${req.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${req.employeeName} (${req.employeeCode})", fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(st.label, bg, fg)
                        }
                        Text("${req.otDate} • ${req.requestedStartTime}-${req.requestedEndTime} • ${req.otCategory}", style = MaterialTheme.typography.bodySmall)
                        Text("Req: ${OvertimeManagementPolicy.formatMinutes(req.requestedMinutes)} | Act: ${OvertimeManagementPolicy.formatMinutes(req.actualMinutes)} | Bill: ${OvertimeManagementPolicy.formatMinutes(req.billableMinutes)}", style = MaterialTheme.typography.bodySmall)
                        Text("Evidence: ${req.evidenceStatus} • Payroll: ${req.payrollImpactStatus}", style = MaterialTheme.typography.bodySmall, color = MedicalTeal)
                        if (state.access.canViewAmounts) {
                            Text("Amount: ${OvertimeManagementPolicy.formatPaise(req.calculatedAmountPaise, req.currency)} (v${req.policyVersion})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (st == OvertimeRequestStatus.PENDING_HR_VERIFICATION && (isAdmin || state.access.canApprove)) {
                                OutlinedButton(onClick = { onAction(req, "VERIFY") }, modifier = Modifier.height(48.dp)) { Text("Verify") }
                            }
                            if (isAdmin && st in setOf(OvertimeRequestStatus.PENDING_ADMIN_APPROVAL, OvertimeRequestStatus.PENDING_HR_VERIFICATION)) {
                                Button(onClick = { onAction(req, "APPROVE") }, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.height(48.dp)) { Text("Approve") }
                            }
                            if (!st.isTerminal() && (isAdmin || state.access.canApprove)) {
                                OutlinedButton(onClick = { onAction(req, "REJECT") }, modifier = Modifier.height(48.dp)) { Text("Reject") }
                            }
                            TextButton(onClick = { onOpenHistory(req) }, modifier = Modifier.height(48.dp)) { Text("History") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminOtAssignTab(
    state: OvertimeUiState,
    onUpdateForm: ((OvertimeAssignmentFormInput) -> OvertimeAssignmentFormInput) -> Unit,
    onAssignBulk: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.ot_assign_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        item {
            OutlinedTextField(value = state.assignForm.otDate, onValueChange = { v -> onUpdateForm { it.copy(otDate = v) } }, label = { Text(stringResource(R.string.ot_date_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = state.assignForm.startTime, onValueChange = { v -> onUpdateForm { it.copy(startTime = v) } }, label = { Text(stringResource(R.string.ot_start_time)) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = state.assignForm.endTime, onValueChange = { v -> onUpdateForm { it.copy(endTime = v) } }, label = { Text(stringResource(R.string.ot_end_time)) }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
        item { OutlinedTextField(value = state.assignForm.reason, onValueChange = { v -> onUpdateForm { it.copy(reason = v) } }, label = { Text(stringResource(R.string.ot_reason_label)) }, modifier = Modifier.fillMaxWidth()) }
        item { Text("Select Employees (${state.assignForm.selectedEmployeeIds.size} selected)", style = MaterialTheme.typography.labelLarge) }
        items(state.employees.filter { it.isRecordActive() }, key = { it.id }) { emp ->
            val checked = emp.id in state.assignForm.selectedEmployeeIds
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(checked = checked, onCheckedChange = { c ->
                    onUpdateForm { f ->
                        val next = if (c) f.selectedEmployeeIds + emp.id else f.selectedEmployeeIds - emp.id
                        f.copy(selectedEmployeeIds = next)
                    }
                })
                Text("${emp.fullName} (${emp.employeeCode})", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            Button(
                onClick = onAssignBulk,
                enabled = !state.saving && (state.access.isAdmin || state.access.canAssign),
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ot_assign_submit_button"),
            ) { Text(stringResource(R.string.ot_assign_submit)) }
        }
    }
}

@Composable
private fun AdminOtPoliciesTab(
    state: OvertimeUiState,
    onUpdateForm: ((OvertimePolicyFormInput) -> OvertimePolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.ot_create_policy_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        item { OutlinedTextField(value = state.policyForm.policyName, onValueChange = { v -> onUpdateForm { it.copy(policyName = v) } }, label = { Text("Policy Name") }, modifier = Modifier.fillMaxWidth().testTag("ot_policy_name_input")) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = state.policyForm.effectiveFrom, onValueChange = { v -> onUpdateForm { it.copy(effectiveFrom = v) } }, label = { Text("Effective From") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = state.policyForm.minimumOTMinutes, onValueChange = { v -> onUpdateForm { it.copy(minimumOTMinutes = v) } }, label = { Text("Min Min") }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = state.policyForm.maximumOTMinutesPerDay, onValueChange = { v -> onUpdateForm { it.copy(maximumOTMinutesPerDay = v) } }, label = { Text("Max/Day Min") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = state.policyForm.maximumOTHoursPerMonth, onValueChange = { v -> onUpdateForm { it.copy(maximumOTHoursPerMonth = v) } }, label = { Text("Max/Month Hr") }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(OvertimeCalculationMethod.entries) { m ->
                    FilterChip(selected = state.policyForm.calculationMethod == m, onClick = { onUpdateForm { it.copy(calculationMethod = m) } }, label = { Text(m.label) })
                }
            }
        }
        item {
            Button(
                onClick = onSavePolicy,
                enabled = !state.saving && (state.access.isAdmin || state.access.canManagePolicies),
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ot_save_policy_button"),
            ) { Text(stringResource(R.string.ot_save_policy)) }
        }
        items(state.policies, key = { it.id }) { p ->
            FoundationCard {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("${p.policyName} (v${p.version}) — ${p.policyStatus}", fontWeight = FontWeight.SemiBold)
                    Text("${p.calculationMethod} • Min ${p.minimumOTMinutes}m • Max ${p.maximumOTMinutesPerDay}m/d • ${p.maximumOTHoursPerMonth}h/mo", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AdminOtRatesTab(
    state: OvertimeUiState,
    onUpdateForm: ((OvertimeRateFormInput) -> OvertimeRateFormInput) -> Unit,
    onSaveRate: () -> Unit,
) {
    if (!state.access.isAdmin && !state.access.canManageRates) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.ot_rate_restricted), style = MaterialTheme.typography.bodyMedium, color = StatusErrorFg)
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.ot_create_rate_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
        item { OutlinedTextField(value = state.rateForm.label, onValueChange = { v -> onUpdateForm { it.copy(label = v) } }, label = { Text("Rate Label") }, modifier = Modifier.fillMaxWidth()) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(OvertimeCategory.entries) { c ->
                    FilterChip(selected = state.rateForm.category == c, onClick = { onUpdateForm { it.copy(category = c) } }, label = { Text(c.label) })
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = state.rateForm.hourlyRateRupees, onValueChange = { v -> onUpdateForm { it.copy(hourlyRateRupees = v) } }, label = { Text("Hourly Rate") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = state.rateForm.multiplierDecimal, onValueChange = { v -> onUpdateForm { it.copy(multiplierDecimal = v) } }, label = { Text("Multiplier") }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
        item { OutlinedTextField(value = state.rateForm.effectiveFrom, onValueChange = { v -> onUpdateForm { it.copy(effectiveFrom = v) } }, label = { Text("Effective From (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item {
            Button(
                onClick = onSaveRate,
                enabled = !state.saving,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(stringResource(R.string.ot_save_rate)) }
        }
        items(state.rates, key = { it.id }) { r ->
            FoundationCard {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("${r.label} (${r.category})", fontWeight = FontWeight.SemiBold)
                    Text("${OvertimeManagementPolicy.formatPaise(r.hourlyRatePaise, r.currency)} × ${r.multiplierDecimal} • ${r.effectiveFrom}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AdminOtReportsTab(
    state: OvertimeUiState,
    onSelectReportType: (OvertimeReportType) -> Unit,
    onExportCsv: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(OvertimeReportType.entries) { rt ->
                    FilterChip(selected = state.selectedReportType == rt, onClick = { onSelectReportType(rt) }, label = { Text(rt.label) })
                }
            }
        }
        item {
            OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ot_export_csv_button")) {
                Text(stringResource(R.string.acr_export_csv))
            }
        }
        items(state.reportRows) { row ->
            FoundationCard {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(row.primaryLabel, fontWeight = FontWeight.SemiBold)
                        Text(row.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(row.valueLabel, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                        Text(row.statusLabel, style = MaterialTheme.typography.bodySmall, color = MedicalTeal)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminOtSettingsTab(
    state: OvertimeUiState,
    isAdmin: Boolean,
    onSaveConfig: (OvertimeHospitalConfig) -> Unit,
) {
    if (!isAdmin) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.ot_admin_only_settings), color = StatusErrorFg)
        }
        return
    }
    var mode by remember(state.config) { mutableStateOf(state.config.parsedApprovalMode()) }
    var sod by remember(state.config) { mutableStateOf(state.config.requireSeparationOfDuties) }
    var allowCancel by remember(state.config) { mutableStateOf(state.config.allowEmployeeCancelPending) }
    var allowViewAmt by remember(state.config) { mutableStateOf(state.config.allowEmployeeViewAmount) }
    var currency by remember(state.config) { mutableStateOf(state.config.currencyCode) }

    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.ot_workflow_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(OvertimeApprovalMode.entries) { m ->
                FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Require separation of duties")
            Switch(checked = sod, onCheckedChange = { sod = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.acr_toggle_cancel))
            Switch(checked = allowCancel, onCheckedChange = { allowCancel = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Allow employees to view OT amounts")
            Switch(checked = allowViewAmt, onCheckedChange = { allowViewAmt = it })
        }
        OutlinedTextField(value = currency, onValueChange = { currency = it }, label = { Text("Currency Code (e.g. INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSaveConfig(state.config.copy(approvalMode = mode.name, requireSeparationOfDuties = sod, allowEmployeeCancelPending = allowCancel, allowEmployeeViewAmount = allowViewAmt, currencyCode = currency)) },
            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text(stringResource(R.string.acr_save_workflow)) }
    }
}
