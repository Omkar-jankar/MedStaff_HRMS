package com.example.presentation.attendance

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
import com.example.models.AttendanceCorrectionConfig
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceCorrectionType
import com.example.models.CorrectionApprovalMode
import com.example.models.CorrectionDashboardFilter
import com.example.models.CorrectionReportType
import com.example.models.CorrectionWorkspaceTab
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import com.example.utils.DateTimeUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAttendanceCorrectionDashboardScreen(
    state: CorrectionUiState,
    isAdmin: Boolean,
    canManageAttendance: Boolean,
    onSelectTab: (CorrectionWorkspaceTab) -> Unit,
    onUpdateFilter: (CorrectionDashboardFilter) -> Unit,
    onSelectReportType: (CorrectionReportType) -> Unit,
    onHrVerify: (AttendanceCorrectionRequest, String) -> Unit,
    onAdminApprove: (AttendanceCorrectionRequest, String) -> Unit,
    onReject: (AttendanceCorrectionRequest, String) -> Unit,
    onApply: (AttendanceCorrectionRequest) -> Unit,
    onOpenHistory: (AttendanceCorrectionRequest) -> Unit,
    onDismissHistory: () -> Unit,
    onSaveConfig: (AttendanceCorrectionConfig) -> Unit,
    onExportCsv: () -> Unit,
    onDismissCsv: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var actionDialog by remember { mutableStateOf<Pair<AttendanceCorrectionRequest, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.acr_admin_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("acr_admin_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = onExportCsv, modifier = Modifier.testTag("acr_export_csv_button")) {
                        Icon(Icons.Outlined.Download, contentDescription = stringResource(R.string.acr_export_csv))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyPrimary,
                    titleContentColor = PureWhite,
                    navigationIconContentColor = PureWhite,
                    actionIconContentColor = PureWhite,
                ),
            )
        },
        modifier = Modifier.testTag("acr_admin_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = state.workspaceTab.ordinal) {
                CorrectionWorkspaceTab.entries.forEach { tab ->
                    Tab(
                        selected = state.workspaceTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("acr_admin_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            when (state.workspaceTab) {
                CorrectionWorkspaceTab.DASHBOARD -> CorrectionDashboardTab(state)
                CorrectionWorkspaceTab.REQUESTS -> CorrectionRequestsTab(
                    state = state,
                    isAdmin = isAdmin,
                    canManageAttendance = canManageAttendance,
                    onUpdateFilter = onUpdateFilter,
                    onAction = { req, act -> actionDialog = req to act },
                    onApply = onApply,
                    onOpenHistory = onOpenHistory,
                )
                CorrectionWorkspaceTab.REPORTS -> CorrectionReportsTab(
                    state = state,
                    onSelectReportType = onSelectReportType,
                    onExportCsv = onExportCsv,
                )
                CorrectionWorkspaceTab.SETTINGS -> CorrectionSettingsTab(
                    config = state.config,
                    isAdmin = isAdmin,
                    saving = state.saving,
                    onSaveConfig = onSaveConfig,
                )
            }
        }
    }

    actionDialog?.let { (req, action) ->
        var remarks by remember(req.id, action) { mutableStateOf("") }
        val isReject = action == "REJECT"
        val title = when (action) {
            "VERIFY" -> stringResource(R.string.acr_action_verify)
            "APPROVE" -> stringResource(R.string.acr_action_approve)
            else -> stringResource(R.string.acr_action_reject)
        }
        AlertDialog(
            onDismissRequest = { actionDialog = null },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text(if (isReject) stringResource(R.string.acr_rejection_remarks_req) else stringResource(R.string.acr_remarks_optional)) },
                    modifier = Modifier.fillMaxWidth().testTag("acr_dialog_remarks_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (action) {
                            "VERIFY" -> onHrVerify(req, remarks)
                            "APPROVE" -> onAdminApprove(req, remarks)
                            "REJECT" -> onReject(req, remarks)
                        }
                        actionDialog = null
                    },
                    enabled = !isReject || remarks.trim().length >= 3,
                    modifier = Modifier.testTag("acr_dialog_confirm_button"),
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
            title = { Text("${stringResource(R.string.acr_history_title)} · ${req.attendanceDate}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(stringResource(R.string.acr_approval_trail), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    if (state.selectedRequestHistory.isEmpty()) {
                        item { Text("—", style = MaterialTheme.typography.bodySmall) }
                    } else {
                        items(state.selectedRequestHistory, key = { it.id }) { h ->
                            Column {
                                Text("${h.action} (${h.previousStatus} → ${h.newStatus})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text("${h.actorLabel} · ${h.remarks}", style = MaterialTheme.typography.bodySmall)
                                Text(DateTimeUtils.formatTimestamp(h.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item {
                        Text(stringResource(R.string.acr_version_history), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    if (state.selectedAttendanceVersions.isEmpty()) {
                        item { Text("—", style = MaterialTheme.typography.bodySmall) }
                    } else {
                        items(state.selectedAttendanceVersions, key = { it.id }) { v ->
                            Column {
                                Text("v${v.versionNumber} · ${v.previousStatus} → ${v.newStatus}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text("In: ${v.previousCheckIn ?: "—"} → ${v.newCheckIn ?: "—"} | Out: ${v.previousCheckOut ?: "—"} → ${v.newCheckOut ?: "—"}", style = MaterialTheme.typography.bodySmall)
                                Text("GPS preserved: ${v.preservedCheckInDistance?.toInt() ?: "—"}m · Selfie: ${v.preservedCheckInSelfieStatus}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                            }
                        }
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
            text = { Text(csv.take(1800), style = MaterialTheme.typography.labelSmall) },
            confirmButton = { TextButton(onClick = onDismissCsv) { Text(stringResource(R.string.stf_close)) } },
        )
    }
}

@Composable
private fun CorrectionDashboardTab(state: CorrectionUiState) {
    val m = state.metrics
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPillCustom(
                        label = "Mode: ${state.config.parsedApprovalMode().label}",
                        containerColor = StatusWarningBg,
                        contentColor = StatusWarningFg,
                    )
                    Text(
                        text = stringResource(R.string.acr_spark_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(stringResource(R.string.acr_metric_total), m.totalRequests, Modifier.weight(1f))
                KpiCard(stringResource(R.string.acr_metric_pending_hr), m.pendingHrVerification, Modifier.weight(1f))
                KpiCard(stringResource(R.string.acr_metric_pending_admin), m.pendingAdminApproval, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard(stringResource(R.string.acr_metric_approved), m.approved, Modifier.weight(1f))
                KpiCard(stringResource(R.string.acr_metric_rejected), m.rejected, Modifier.weight(1f))
                KpiCard(stringResource(R.string.acr_metric_applied), m.applied, Modifier.weight(1f))
            }
        }
        item {
            KpiCard(stringResource(R.string.acr_metric_failed), m.failed, Modifier.fillMaxWidth())
        }
        if (state.payrollRefs.isNotEmpty()) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.acr_payroll_refs_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        state.payrollRefs.take(5).forEach { ref ->
                            Text("${ref.employeeCode} (${ref.periodMonth}) · ${ref.status}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(label: String, value: Int, modifier: Modifier = Modifier) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = NavyPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CorrectionRequestsTab(
    state: CorrectionUiState,
    isAdmin: Boolean,
    canManageAttendance: Boolean,
    onUpdateFilter: (CorrectionDashboardFilter) -> Unit,
    onAction: (AttendanceCorrectionRequest, String) -> Unit,
    onApply: (AttendanceCorrectionRequest) -> Unit,
    onOpenHistory: (AttendanceCorrectionRequest) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = state.filter.searchQuery,
                onValueChange = { onUpdateFilter(state.filter.copy(searchQuery = it)) },
                label = { Text(stringResource(R.string.acr_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("acr_search_input"),
            )
        }
        item {
            OutlinedTextField(
                value = state.filter.dateIso,
                onValueChange = { onUpdateFilter(state.filter.copy(dateIso = it)) },
                label = { Text(stringResource(R.string.acr_filter_date)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = state.filter.status == null,
                        onClick = { onUpdateFilter(state.filter.copy(status = null)) },
                        label = { Text("All Status") },
                        modifier = Modifier.height(48.dp),
                    )
                }
                items(
                    listOf(
                        AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
                        AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
                        AttendanceCorrectionStatus.APPROVED,
                        AttendanceCorrectionStatus.APPLIED,
                        AttendanceCorrectionStatus.REJECTED,
                        AttendanceCorrectionStatus.FAILED,
                    ),
                ) { st ->
                    FilterChip(
                        selected = state.filter.status == st,
                        onClick = { onUpdateFilter(state.filter.copy(status = st)) },
                        label = { Text(st.label) },
                        modifier = Modifier.height(48.dp),
                    )
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = state.filter.correctionType == null,
                        onClick = { onUpdateFilter(state.filter.copy(correctionType = null)) },
                        label = { Text("All Types") },
                        modifier = Modifier.height(48.dp),
                    )
                }
                items(AttendanceCorrectionType.entries) { t ->
                    FilterChip(
                        selected = state.filter.correctionType == t,
                        onClick = { onUpdateFilter(state.filter.copy(correctionType = t)) },
                        label = { Text(t.label) },
                        modifier = Modifier.height(48.dp),
                    )
                }
            }
        }

        if (state.filteredRequests.isEmpty()) {
            item {
                FoundationCard {
                    Text(stringResource(R.string.acr_empty_requests), modifier = Modifier.padding(20.dp))
                }
            }
        } else {
            items(state.filteredRequests, key = { it.id }) { req ->
                val st = req.parsedStatus()
                val isSelf = req.employeeUserId == state.access.uid
                FoundationCard(modifier = Modifier.testTag("acr_admin_req_${req.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${req.employeeName} (${req.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("${req.attendanceDate} · ${req.parsedType().label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPillCustom(
                                label = st.label,
                                containerColor = correctionStatusBg(st),
                                contentColor = correctionStatusFg(st),
                            )
                        }
                        // Original vs Requested comparison
                        Text(
                            text = "Original: In ${req.originalCheckIn ?: "—"} | Out ${req.originalCheckOut ?: "—"} | ${req.originalAttendanceStatus}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Requested: In ${req.requestedCheckIn ?: "—"} | Out ${req.requestedCheckOut ?: "—"} | ${req.requestedAttendanceStatus ?: req.originalAttendanceStatus}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = NavyPrimary,
                        )
                        Text(
                            text = "Reason: ${req.reason}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "GPS Preserved: ${req.originalCheckInDistance?.toInt() ?: "—"}m · Selfie: ${req.originalCheckInSelfieStatus} · Doc: ${req.supportingDocumentStatus}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        req.failureReason?.takeIf { it.isNotBlank() }?.let { err ->
                            Text("Failure: $err", style = MaterialTheme.typography.labelSmall, color = StatusErrorFg)
                        }
                        if (isSelf && st.isPendingReview()) {
                            Text(stringResource(R.string.acr_self_approval_blocked), style = MaterialTheme.typography.labelSmall, color = StatusErrorFg)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (canManageAttendance && !isAdmin && !isSelf && st == AttendanceCorrectionStatus.PENDING_HR_VERIFICATION) {
                                Button(
                                    onClick = { onAction(req, "VERIFY") },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.height(48.dp).testTag("acr_verify_${req.id}"),
                                ) { Text(stringResource(R.string.acr_action_verify)) }
                            }
                            if (isAdmin && !isSelf && st in setOf(AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL, AttendanceCorrectionStatus.PENDING_HR_VERIFICATION)) {
                                Button(
                                    onClick = { onAction(req, "APPROVE") },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.height(48.dp).testTag("acr_approve_${req.id}"),
                                ) { Text(stringResource(R.string.acr_action_approve)) }
                            }
                            if (canManageAttendance && !isSelf && st.isPendingReview()) {
                                OutlinedButton(
                                    onClick = { onAction(req, "REJECT") },
                                    modifier = Modifier.height(48.dp).testTag("acr_reject_${req.id}"),
                                ) { Text(stringResource(R.string.acr_action_reject)) }
                            }
                            if (canManageAttendance && st in setOf(AttendanceCorrectionStatus.APPROVED, AttendanceCorrectionStatus.FAILED)) {
                                Button(
                                    onClick = { onApply(req) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MedicalTeal, contentColor = PureWhite),
                                    modifier = Modifier.height(48.dp).testTag("acr_apply_${req.id}"),
                                ) { Text(stringResource(if (st == AttendanceCorrectionStatus.FAILED) R.string.acr_action_retry else R.string.acr_action_apply)) }
                            }
                            TextButton(onClick = { onOpenHistory(req) }, modifier = Modifier.height(48.dp)) {
                                Text(stringResource(R.string.acr_history_title))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CorrectionReportsTab(
    state: CorrectionUiState,
    onSelectReportType: (CorrectionReportType) -> Unit,
    onExportCsv: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CorrectionReportType.entries) { type ->
                    FilterChip(
                        selected = state.selectedReportType == type,
                        onClick = { onSelectReportType(type) },
                        label = { Text(type.label) },
                        modifier = Modifier.height(48.dp),
                    )
                }
            }
        }
        item {
            Button(
                onClick = onExportCsv,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(stringResource(R.string.acr_export_csv)) }
        }
        if (state.reportRows.isEmpty()) {
            item { FoundationCard { Text(stringResource(R.string.acr_empty_requests), modifier = Modifier.padding(16.dp)) } }
        } else {
            items(state.reportRows, key = { it.groupLabel }) { row ->
                FoundationCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.groupLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Pending: ${row.pendingCount} · Applied: ${row.appliedCount} · Rejected: ${row.rejectedCount}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(row.count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NavyPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun CorrectionSettingsTab(
    config: AttendanceCorrectionConfig,
    isAdmin: Boolean,
    saving: Boolean,
    onSaveConfig: (AttendanceCorrectionConfig) -> Unit,
) {
    var mode by remember(config.approvalMode) { mutableStateOf(config.parsedApprovalMode()) }
    var sod by remember(config.requireSeparationOfDuties) { mutableStateOf(config.requireSeparationOfDuties) }
    var future by remember(config.allowFutureAttendanceDates) { mutableStateOf(config.allowFutureAttendanceDates) }
    var cancel by remember(config.allowEmployeeCancelPending) { mutableStateOf(config.allowEmployeeCancelPending) }
    var docReq by remember(config.requireDocumentForMissingPunch) { mutableStateOf(config.requireDocumentForMissingPunch) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.acr_workflow_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (!isAdmin) {
                        Text(stringResource(R.string.acr_admin_only_workflow), style = MaterialTheme.typography.bodySmall, color = StatusErrorFg)
                    }
                    CorrectionApprovalMode.entries.forEach { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = { if (isAdmin) mode = option },
                            label = { Text(option.label) },
                            enabled = isAdmin,
                            modifier = Modifier.height(48.dp),
                        )
                    }
                    ToggleRow(stringResource(R.string.acr_toggle_sod), sod, isAdmin) { sod = it }
                    ToggleRow(stringResource(R.string.acr_toggle_future), future, isAdmin) { future = it }
                    ToggleRow(stringResource(R.string.acr_toggle_cancel), cancel, isAdmin) { cancel = it }
                    ToggleRow(stringResource(R.string.acr_toggle_doc_req), docReq, isAdmin) { docReq = it }
                    if (isAdmin) {
                        Button(
                            onClick = {
                                onSaveConfig(
                                    config.copy(
                                        approvalMode = mode.name,
                                        requireSeparationOfDuties = sod,
                                        allowFutureAttendanceDates = future,
                                        allowEmployeeCancelPending = cancel,
                                        requireDocumentForMissingPunch = docReq,
                                    ),
                                )
                            },
                            enabled = !saving,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("acr_save_config_button"),
                        ) { Text(stringResource(R.string.acr_save_workflow)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
