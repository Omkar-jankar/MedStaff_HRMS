package com.example.presentation.leave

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
import androidx.compose.material.icons.outlined.Download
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
import com.example.models.Employee
import com.example.models.LeaveAccrualFrequency
import com.example.models.LeaveApprovalMode
import com.example.models.LeaveBalanceTxType
import com.example.models.LeaveDashboardFilter
import com.example.models.LeaveHospitalConfig
import com.example.models.LeavePolicyDefinition
import com.example.models.LeavePolicyFormInput
import com.example.models.LeaveReportType
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.LeaveTypeDefinition
import com.example.models.LeaveTypeFormInput
import com.example.models.LeaveWorkspaceTab
import com.example.models.LeaveYearType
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
fun AdminLeaveDashboardScreen(
    state: LeaveUiState,
    isAdmin: Boolean,
    onSelectTab: (LeaveWorkspaceTab) -> Unit,
    onUpdateFilter: (LeaveDashboardFilter) -> Unit,
    onSelectReportType: (LeaveReportType) -> Unit,
    onUpdateTypeForm: ((LeaveTypeFormInput) -> LeaveTypeFormInput) -> Unit,
    onSaveType: () -> Unit,
    onUpdatePolicyForm: ((LeavePolicyFormInput) -> LeavePolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
    onAdjustBalance: (Employee, LeaveTypeDefinition, Double, LeaveBalanceTxType, String) -> Unit,
    onRunAccrual: (LeavePolicyDefinition, String, String, String) -> Unit,
    onHrVerify: (LeaveApplication, String) -> Unit,
    onAdminApprove: (LeaveApplication, String) -> Unit,
    onReject: (LeaveApplication, String) -> Unit,
    onCancel: (LeaveApplication, String) -> Unit,
    onOpenHistory: (LeaveApplication) -> Unit,
    onDismissHistory: () -> Unit,
    onSaveConfig: (LeaveHospitalConfig) -> Unit,
    onExportCsv: () -> Unit,
    onDismissCsv: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var actionDialog by remember { mutableStateOf<Pair<LeaveApplication, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.lv_admin_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("lv_admin_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyPrimary, titleContentColor = PureWhite, navigationIconContentColor = PureWhite),
            )
        },
        modifier = Modifier.testTag("lv_admin_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = state.workspaceTab.ordinal, edgePadding = 8.dp) {
                LeaveWorkspaceTab.entries.forEach { tab ->
                    Tab(
                        selected = state.workspaceTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("lv_admin_tab_${tab.name.lowercase()}"),
                    )
                }
            }
            when (state.workspaceTab) {
                LeaveWorkspaceTab.DASHBOARD -> AdminLeaveKpiTab(state)
                LeaveWorkspaceTab.REQUESTS -> AdminLeaveRequestsTab(
                    state = state,
                    isAdmin = isAdmin,
                    onUpdateFilter = onUpdateFilter,
                    onAction = { req, act -> actionDialog = req to act },
                    onOpenHistory = onOpenHistory,
                )
                LeaveWorkspaceTab.TYPES_POLICIES -> AdminTypesPoliciesTab(
                    state = state,
                    canEdit = isAdmin || state.access.canManagePolicies,
                    onUpdateTypeForm = onUpdateTypeForm,
                    onSaveType = onSaveType,
                    onUpdatePolicyForm = onUpdatePolicyForm,
                    onSavePolicy = onSavePolicy,
                )
                LeaveWorkspaceTab.BALANCES -> AdminBalancesTab(
                    state = state,
                    canAdjust = isAdmin || state.access.canManageBalances,
                    onAdjustBalance = onAdjustBalance,
                )
                LeaveWorkspaceTab.ACCRUAL -> AdminAccrualTab(
                    state = state,
                    canProcess = isAdmin || state.access.canProcessAccrual,
                    onRunAccrual = onRunAccrual,
                )
                LeaveWorkspaceTab.REPORTS -> AdminReportsTab(
                    state = state,
                    onSelectReportType = onSelectReportType,
                    onExportCsv = onExportCsv,
                )
                LeaveWorkspaceTab.SETTINGS -> AdminSettingsTab(
                    state = state,
                    isAdmin = isAdmin,
                    onSaveConfig = onSaveConfig,
                )
            }
        }
    }

    actionDialog?.let { (req, act) ->
        var remarks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { actionDialog = null },
            title = { Text("$act — ${req.leaveCode}") },
            text = {
                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text(if (act == "REJECT" || act == "CANCEL") stringResource(R.string.acr_rejection_remarks_req) else stringResource(R.string.acr_remarks_optional)) },
                    modifier = Modifier.fillMaxWidth().testTag("lv_dialog_remarks"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (act) {
                            "VERIFY" -> onHrVerify(req, remarks)
                            "APPROVE" -> onAdminApprove(req, remarks)
                            "REJECT" -> onReject(req, remarks)
                            "CANCEL" -> onCancel(req, remarks)
                        }
                        actionDialog = null
                    },
                    modifier = Modifier.testTag("lv_dialog_confirm"),
                ) { Text(stringResource(R.string.stf_confirm)) }
            },
            dismissButton = { TextButton(onClick = { actionDialog = null }) { Text(stringResource(R.string.stf_cancel)) } },
        )
    }

    state.historyDialogRequest?.let { req ->
        AlertDialog(
            onDismissRequest = onDismissHistory,
            title = { Text("${stringResource(R.string.lv_history_title)} — ${req.leaveCode}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.selectedRequestHistory, key = { it.id }) { h ->
                        Text("• ${h.action}: ${h.newStatus} (${h.actorLabel}) ${h.remarks.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismissHistory) { Text(stringResource(R.string.stf_close)) } },
        )
    }

    state.exportCsvPreview?.let { csv ->
        AlertDialog(
            onDismissRequest = onDismissCsv,
            title = { Text(stringResource(R.string.acr_export_csv)) },
            text = { Text(csv.take(1800), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = onDismissCsv) { Text(stringResource(R.string.stf_close)) } },
        )
    }
}

@Composable
private fun AdminLeaveKpiTab(state: LeaveUiState) {
    val m = state.metrics
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FoundationCard {
                Text(stringResource(R.string.lv_spark_notice), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg, modifier = Modifier.padding(14.dp))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_kpi_on_leave_today), m.onLeaveToday.toString())
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_kpi_pending_hr), m.pendingHrVerification.toString())
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_kpi_pending_admin), m.pendingAdminApproval.toString())
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_kpi_approved_month), m.approvedThisMonth.toString())
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_rejected), m.rejectedRequests.toString())
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_kpi_emergency), m.emergencyRequests.toString())
                KpiCard(Modifier.weight(1f), stringResource(R.string.lv_kpi_unpaid), m.unpaidRequests.toString())
            }
        }
    }
}

@Composable
private fun AdminLeaveRequestsTab(
    state: LeaveUiState,
    isAdmin: Boolean,
    onUpdateFilter: (LeaveDashboardFilter) -> Unit,
    onAction: (LeaveApplication, String) -> Unit,
    onOpenHistory: (LeaveApplication) -> Unit,
) {
    val canManage = isAdmin || state.access.canManageRequests
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = state.filter.searchQuery,
                onValueChange = { onUpdateFilter(state.filter.copy(searchQuery = it)) },
                label = { Text(stringResource(R.string.acr_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("lv_search_input"),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = state.filter.status == null,
                        onClick = { onUpdateFilter(state.filter.copy(status = null)) },
                        label = { Text("All") },
                    )
                }
                items(LeaveRequestStatus.entries) { st ->
                    FilterChip(
                        selected = state.filter.status == st,
                        onClick = { onUpdateFilter(state.filter.copy(status = st)) },
                        label = { Text(st.label) },
                    )
                }
            }
        }
        if (state.filteredRequests.isEmpty()) {
            item { Text(stringResource(R.string.lv_empty_requests), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(state.filteredRequests, key = { it.id }) { req ->
                val status = req.parsedStatus()
                val (bg, fg) = when (status) {
                    LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED -> StatusVerifiedBg to StatusVerifiedFg
                    LeaveRequestStatus.REJECTED, LeaveRequestStatus.CANCELLED -> StatusErrorBg to StatusErrorFg
                    else -> StatusWarningBg to StatusWarningFg
                }
                FoundationCard(modifier = Modifier.testTag("lv_admin_req_${req.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${req.employeeName} (${req.employeeCode})", fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(status.label, bg, fg)
                        }
                        Text("${req.leaveCode} • ${req.fromDate} → ${req.toDate} (${req.applicableLeaveDays}d, ${req.parsedHalfDay().label})", style = MaterialTheme.typography.bodySmall)
                        if (req.emergency || req.postFacto || req.hasRosterConflict || req.hasShortageRisk) {
                            Text(
                                buildString {
                                    if (req.emergency) append("[EMERGENCY] ")
                                    if (req.postFacto) append("[POST-FACTO] ")
                                    if (req.hasRosterConflict) append("[ROSTER CONFLICT] ")
                                    if (req.hasShortageRisk) append("[SHORTAGE RISK]")
                                },
                                color = StatusErrorFg,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Text("${req.reason} • Doc: ${req.documentStatus} • ${req.validationStatus}", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (canManage && status == LeaveRequestStatus.PENDING_HR_VERIFICATION && !isAdmin) {
                                Button(onClick = { onAction(req, "VERIFY") }, modifier = Modifier.height(48.dp).testTag("lv_verify_${req.id}")) { Text("Verify") }
                            }
                            if (isAdmin && status in setOf(LeaveRequestStatus.PENDING_ADMIN_APPROVAL, LeaveRequestStatus.PENDING_HR_VERIFICATION)) {
                                Button(
                                    onClick = { onAction(req, "APPROVE") },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.height(48.dp).testTag("lv_approve_${req.id}"),
                                ) { Text("Approve") }
                            }
                            if (canManage && !status.isTerminal()) {
                                OutlinedButton(onClick = { onAction(req, "REJECT") }, modifier = Modifier.height(48.dp).testTag("lv_reject_${req.id}")) { Text("Reject") }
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
private fun AdminTypesPoliciesTab(
    state: LeaveUiState,
    canEdit: Boolean,
    onUpdateTypeForm: ((LeaveTypeFormInput) -> LeaveTypeFormInput) -> Unit,
    onSaveType: () -> Unit,
    onUpdatePolicyForm: ((LeavePolicyFormInput) -> LeavePolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (canEdit) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.lv_create_type_title), fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.typeForm.code,
                                onValueChange = { v -> onUpdateTypeForm { it.copy(code = v.uppercase()) } },
                                label = { Text("Code (e.g. CL)") },
                                singleLine = true,
                                modifier = Modifier.weight(0.4f).testTag("lv_type_code_input"),
                            )
                            OutlinedTextField(
                                value = state.typeForm.name,
                                onValueChange = { v -> onUpdateTypeForm { it.copy(name = v) } },
                                label = { Text("Leave Name") },
                                singleLine = true,
                                modifier = Modifier.weight(0.6f).testTag("lv_type_name_input"),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Paid leave")
                            Switch(checked = state.typeForm.paid, onCheckedChange = { c -> onUpdateTypeForm { it.copy(paid = c) } })
                        }
                        Button(onClick = onSaveType, enabled = !state.saving, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_save_type_button")) {
                            Text(stringResource(R.string.lv_save_type))
                        }
                    }
                }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.lv_create_policy_title), fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.leaveTypes, key = { it.id }) { lt ->
                                FilterChip(
                                    selected = state.policyForm.leaveTypeId == lt.id,
                                    onClick = { onUpdatePolicyForm { it.copy(leaveTypeId = lt.id, paid = lt.paid) } },
                                    label = { Text(lt.code) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.policyForm.annualEntitlementDays,
                                onValueChange = { v -> onUpdatePolicyForm { it.copy(annualEntitlementDays = v) } },
                                label = { Text("Annual Days") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.policyForm.effectiveFromIso,
                                onValueChange = { v -> onUpdatePolicyForm { it.copy(effectiveFromIso = v) } },
                                label = { Text("Effective From") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(LeaveAccrualFrequency.entries) { f ->
                                FilterChip(
                                    selected = state.policyForm.accrualFrequency == f,
                                    onClick = { onUpdatePolicyForm { it.copy(accrualFrequency = f) } },
                                    label = { Text(f.label) },
                                )
                            }
                        }
                        Button(onClick = onSavePolicy, enabled = !state.saving, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_save_policy_button")) {
                            Text(stringResource(R.string.lv_save_policy))
                        }
                    }
                }
            }
        }
        items(state.leavePolicies, key = { it.id }) { p ->
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("${p.leaveCode} v${p.version} • ${p.annualEntitlementDays}d (${p.accrualFrequency})", fontWeight = FontWeight.SemiBold)
                    Text("${p.effectiveFromIso} → ${p.effectiveToIso.ifBlank { "Open" }} • ${p.status}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AdminBalancesTab(
    state: LeaveUiState,
    canAdjust: Boolean,
    onAdjustBalance: (Employee, LeaveTypeDefinition, Double, LeaveBalanceTxType, String) -> Unit,
) {
    var selectedEmpId by remember { mutableStateOf("") }
    var selectedTypeId by remember { mutableStateOf("") }
    var deltaText by remember { mutableStateOf("") }
    var reasonText by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (canAdjust && state.employees.isNotEmpty() && state.leaveTypes.isNotEmpty()) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.lv_adjust_balance_title), fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.employees.take(20), key = { it.id }) { emp ->
                                FilterChip(selected = selectedEmpId == emp.id, onClick = { selectedEmpId = emp.id }, label = { Text(emp.employeeCode) })
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.leaveTypes, key = { it.id }) { lt ->
                                FilterChip(selected = selectedTypeId == lt.id, onClick = { selectedTypeId = lt.id }, label = { Text(lt.code) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = deltaText, onValueChange = { deltaText = it }, label = { Text("Delta (+/- days)") }, singleLine = true, modifier = Modifier.weight(0.45f))
                            OutlinedTextField(value = reasonText, onValueChange = { reasonText = it }, label = { Text("Reason (req)") }, singleLine = true, modifier = Modifier.weight(0.55f))
                        }
                        Button(
                            onClick = {
                                val emp = state.employees.firstOrNull { it.id == selectedEmpId }
                                val lt = state.leaveTypes.firstOrNull { it.id == selectedTypeId }
                                val delta = deltaText.toDoubleOrNull()
                                if (emp != null && lt != null && delta != null) {
                                    onAdjustBalance(emp, lt, delta, LeaveBalanceTxType.MANUAL_ADJUSTMENT, reasonText)
                                    deltaText = ""; reasonText = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_adjust_balance_button"),
                        ) { Text(stringResource(R.string.lv_apply_adjustment)) }
                    }
                }
            }
        }
        items(state.allBalances, key = { it.employeeId }) { bal ->
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${bal.employeeName} (${bal.employeeCode})", fontWeight = FontWeight.SemiBold)
                    Text("Total Available Paid: ${bal.totalAvailablePaid()} d • Year: ${bal.leaveYearLabel}", style = MaterialTheme.typography.bodySmall, color = MedicalTeal)
                }
            }
        }
    }
}

@Composable
private fun AdminAccrualTab(
    state: LeaveUiState,
    canProcess: Boolean,
    onRunAccrual: (LeavePolicyDefinition, String, String, String) -> Unit,
) {
    var selectedPolicyId by remember { mutableStateOf("") }
    var periodKey by remember { mutableStateOf(state.todayIso.take(7)) }
    var startIso by remember { mutableStateOf("${state.todayIso.take(7)}-01") }
    var endIso by remember { mutableStateOf(state.todayIso) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FoundationCard {
                Text(stringResource(R.string.lv_accrual_scheduling_notice), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg, modifier = Modifier.padding(14.dp))
            }
        }
        if (canProcess) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.lv_run_manual_accrual), fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.leavePolicies.filter { it.isActive() }, key = { it.id }) { p ->
                                FilterChip(selected = selectedPolicyId == p.id, onClick = { selectedPolicyId = p.id }, label = { Text("${p.leaveCode} (${p.accrualFrequency})") })
                            }
                        }
                        OutlinedTextField(value = periodKey, onValueChange = { periodKey = it }, label = { Text("Period Key (e.g. 2026-12)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = startIso, onValueChange = { startIso = it }, label = { Text("Period Start") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = endIso, onValueChange = { endIso = it }, label = { Text("Period End") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = {
                                val policy = state.leavePolicies.firstOrNull { it.id == selectedPolicyId }
                                if (policy != null) onRunAccrual(policy, periodKey, startIso, endIso)
                            },
                            enabled = !state.saving,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_run_accrual_button"),
                        ) { Text(stringResource(R.string.lv_run_manual_accrual)) }
                    }
                }
            }
        }
        items(state.accrualRuns, key = { it.id }) { run ->
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("${run.periodKey} • ${run.frequency} • ${run.employeesProcessed} staff", fontWeight = FontWeight.SemiBold)
                    Text("+${run.totalDaysAccrued}d accrued • ${run.skippedDuplicates} skipped • ${run.schedulingStatus}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AdminReportsTab(
    state: LeaveUiState,
    onSelectReportType: (LeaveReportType) -> Unit,
    onExportCsv: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(LeaveReportType.entries) { rt ->
                    FilterChip(
                        selected = state.selectedReportType == rt,
                        onClick = { onSelectReportType(rt) },
                        label = { Text(rt.label) },
                    )
                }
            }
        }
        item {
            OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_export_csv_button")) {
                Icon(Icons.Outlined.Download, contentDescription = null)
                Text("  ${stringResource(R.string.acr_export_csv)}")
            }
        }
        items(state.reportRows) { row ->
            FoundationCard {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(row.groupLabel, fontWeight = FontWeight.Medium)
                    Text("${row.count} req • ${row.totalDays}d", color = NavyPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun AdminSettingsTab(
    state: LeaveUiState,
    isAdmin: Boolean,
    onSaveConfig: (LeaveHospitalConfig) -> Unit,
) {
    var draft by remember(state.config) { mutableStateOf(state.config) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            if (!isAdmin) {
                Text(stringResource(R.string.lv_admin_only_settings), color = StatusErrorFg)
            } else {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.lv_workflow_title), fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(LeaveApprovalMode.entries) { m ->
                                FilterChip(selected = draft.approvalMode == m.name, onClick = { draft = draft.copy(approvalMode = m.name) }, label = { Text(m.label) })
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(LeaveYearType.entries) { y ->
                                FilterChip(selected = draft.leaveYearType == y.name, onClick = { draft = draft.copy(leaveYearType = y.name) }, label = { Text(y.label) })
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.acr_toggle_sod))
                            Switch(checked = draft.requireSeparationOfDuties, onCheckedChange = { draft = draft.copy(requireSeparationOfDuties = it) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.acr_toggle_cancel))
                            Switch(checked = draft.allowEmployeeCancelPending, onCheckedChange = { draft = draft.copy(allowEmployeeCancelPending = it) })
                        }
                        Button(onClick = { onSaveConfig(draft) }, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_save_config_button")) {
                            Text(stringResource(R.string.acr_save_workflow))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(modifier: Modifier, label: String, value: String) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = NavyPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}
