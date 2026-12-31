package com.example.presentation.outdoorduty

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.example.domain.usecase.OutdoorDutyManagementPolicy
import com.example.models.OutdoorDutyApprovalMode
import com.example.models.OutdoorDutyAttendanceRule
import com.example.models.OutdoorDutyDashboardFilter
import com.example.models.OutdoorDutyOtRule
import com.example.models.OutdoorDutyPolicyFormInput
import com.example.models.OutdoorDutyReportType
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyWorkflowStatus
import com.example.models.OutdoorDutyWorkspaceTab

private enum class OdDecisionMode { VERIFY, APPROVE, REJECT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminOutdoorDutyDashboardScreen(
    state: OutdoorDutyUiState,
    onSelectTab: (OutdoorDutyWorkspaceTab) -> Unit,
    onUpdateFilter: ((OutdoorDutyDashboardFilter) -> OutdoorDutyDashboardFilter) -> Unit,
    onUpdatePolicyForm: ((OutdoorDutyPolicyFormInput) -> OutdoorDutyPolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
    onSelectReportType: (OutdoorDutyReportType) -> Unit,
    onExportCsv: () -> Unit,
    onDismissCsv: () -> Unit,
    onHrVerify: (OutdoorDutyRequest, String) -> Unit,
    onAdminApprove: (OutdoorDutyRequest, String) -> Unit,
    onReject: (OutdoorDutyRequest, String) -> Unit,
    onMarkIncomplete: (OutdoorDutyRequest) -> Unit,
    onOpenHistory: (OutdoorDutyRequest) -> Unit,
    onDismissHistory: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var decisionTarget by remember { mutableStateOf<Pair<OutdoorDutyRequest, OdDecisionMode>?>(null) }
    var decisionRemarks by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.od_admin_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClicked,
                        modifier = Modifier.testTag("od_admin_back_button"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.od_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 840.dp)
                .testTag("od_admin_screen"),
        ) {
            val tabs = listOf(
                OutdoorDutyWorkspaceTab.REQUESTS to stringResource(R.string.od_admin_tab_requests),
                OutdoorDutyWorkspaceTab.POLICY to stringResource(R.string.od_admin_tab_policy),
                OutdoorDutyWorkspaceTab.REPORTS to stringResource(R.string.od_admin_tab_reports),
                OutdoorDutyWorkspaceTab.AUDIT to stringResource(R.string.od_admin_tab_audit),
            )
            ScrollableTabRow(
                selectedTabIndex = tabs.indexOfFirst { it.first == state.workspaceTab }.coerceAtLeast(0),
                edgePadding = 12.dp,
            ) {
                tabs.forEach { (tab, label) ->
                    Tab(
                        selected = state.workspaceTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(label) },
                        modifier = Modifier.testTag("od_admin_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            if (state.isLoading) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
                return@Column
            }

            state.error?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            state.message?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(msg, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            when (state.workspaceTab) {
                OutdoorDutyWorkspaceTab.REQUESTS -> {
                    val m = state.metrics
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 8 KPI Cards
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OdKpiCard(stringResource(R.string.od_kpi_total), m.totalRequests, Modifier.weight(1f))
                                    OdKpiCard(stringResource(R.string.od_kpi_pending_hr), m.pendingHrVerification, Modifier.weight(1f))
                                    OdKpiCard(stringResource(R.string.od_kpi_pending_admin), m.pendingAdminApproval, Modifier.weight(1f))
                                    OdKpiCard(stringResource(R.string.od_kpi_approved), m.approvedDuties, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OdKpiCard(stringResource(R.string.od_kpi_active), m.activeDuties, Modifier.weight(1f))
                                    OdKpiCard(stringResource(R.string.od_kpi_completed), m.completedDuties, Modifier.weight(1f))
                                    OdKpiCard(stringResource(R.string.od_kpi_incomplete), m.incompleteDuties, Modifier.weight(1f))
                                    OdKpiCard(stringResource(R.string.od_kpi_rejected), m.rejectedRequests, Modifier.weight(1f))
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = state.filter.searchQuery,
                                onValueChange = { q -> onUpdateFilter { it.copy(searchQuery = q) } },
                                label = { Text(stringResource(R.string.od_search_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("od_admin_search_input"),
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val statuses = listOf(
                                    null to "All",
                                    "PENDING_HR_VERIFICATION" to "Pending HR",
                                    "PENDING_ADMIN_APPROVAL" to "Pending Admin",
                                    "APPROVED" to "Approved",
                                    "IN_PROGRESS" to "Active",
                                    "COMPLETED" to "Completed",
                                    "REJECTED" to "Rejected",
                                )
                                statuses.forEach { (st, lbl) ->
                                    FilterChip(
                                        selected = state.filter.statusFilter == st,
                                        onClick = { onUpdateFilter { it.copy(statusFilter = st) } },
                                        label = { Text(lbl) },
                                    )
                                }
                            }
                        }
                        if (state.filteredRequests.isEmpty()) {
                            item { Text(stringResource(R.string.od_empty_requests)) }
                        } else {
                            items(state.filteredRequests, key = { it.id }) { req ->
                                AdminOdRequestCard(
                                    request = req,
                                    canViewEvidence = state.access.canViewEvidenceMetadata,
                                    canVerify = state.access.canApprove && req.parsedWorkflowStatus() in setOf(
                                        OutdoorDutyWorkflowStatus.PENDING,
                                        OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION,
                                    ),
                                    canAdminApprove = state.access.isAdmin && req.isPending(),
                                    canReject = (state.access.isAdmin || state.access.canApprove) && req.isPending(),
                                    onVerify = { decisionTarget = req to OdDecisionMode.VERIFY; decisionRemarks = "" },
                                    onApprove = { decisionTarget = req to OdDecisionMode.APPROVE; decisionRemarks = "" },
                                    onReject = { decisionTarget = req to OdDecisionMode.REJECT; decisionRemarks = "" },
                                    onMarkIncomplete = { onMarkIncomplete(req) },
                                    onHistory = { onOpenHistory(req) },
                                )
                            }
                        }
                    }
                }

                OutdoorDutyWorkspaceTab.POLICY -> {
                    val f = state.policyForm
                    val canEditPolicy = state.access.isAdmin || state.access.canManagePolicies
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Text(
                                if (canEditPolicy) stringResource(R.string.od_policy_subtitle)
                                else stringResource(R.string.od_policy_readonly),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = f.policyName,
                                onValueChange = { v -> onUpdatePolicyForm { it.copy(policyName = v) } },
                                label = { Text(stringResource(R.string.od_policy_name)) },
                                enabled = canEditPolicy,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("od_policy_name_input"),
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.od_policy_enabled))
                                Switch(
                                    checked = f.enabled,
                                    enabled = canEditPolicy,
                                    onCheckedChange = { c -> onUpdatePolicyForm { it.copy(enabled = c) } },
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = f.minNoticeHoursText,
                                    onValueChange = { v -> onUpdatePolicyForm { it.copy(minNoticeHoursText = v) } },
                                    label = { Text(stringResource(R.string.od_policy_notice_hours)) },
                                    enabled = canEditPolicy,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = f.maxDurationMinutesText,
                                    onValueChange = { v -> onUpdatePolicyForm { it.copy(maxDurationMinutesText = v) } },
                                    label = { Text(stringResource(R.string.od_policy_max_duration)) },
                                    enabled = canEditPolicy,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = f.maxDaysPerMonthText,
                                    onValueChange = { v -> onUpdatePolicyForm { it.copy(maxDaysPerMonthText = v) } },
                                    label = { Text(stringResource(R.string.od_policy_max_days)) },
                                    enabled = canEditPolicy,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = f.allowedDestinationDeviationMetersText,
                                    onValueChange = { v -> onUpdatePolicyForm { it.copy(allowedDestinationDeviationMetersText = v) } },
                                    label = { Text(stringResource(R.string.od_policy_deviation)) },
                                    enabled = canEditPolicy,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = f.maxAccuracyMetersText,
                                    onValueChange = { v -> onUpdatePolicyForm { it.copy(maxAccuracyMetersText = v) } },
                                    label = { Text(stringResource(R.string.od_policy_accuracy)) },
                                    enabled = canEditPolicy,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = f.maxLocationAgeSecondsText,
                                    onValueChange = { v -> onUpdatePolicyForm { it.copy(maxLocationAgeSecondsText = v) } },
                                    label = { Text(stringResource(R.string.od_policy_age)) },
                                    enabled = canEditPolicy,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            Text(stringResource(R.string.od_policy_workflow), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutdoorDutyApprovalMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = f.approvalMode == mode,
                                        enabled = canEditPolicy,
                                        onClick = { onUpdatePolicyForm { it.copy(approvalMode = mode) } },
                                        label = { Text(mode.name) },
                                    )
                                }
                            }
                        }
                        item {
                            Text(stringResource(R.string.od_policy_att_rule), style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutdoorDutyAttendanceRule.entries.forEach { rule ->
                                    FilterChip(
                                        selected = f.attendanceRule == rule,
                                        enabled = canEditPolicy,
                                        onClick = { onUpdatePolicyForm { it.copy(attendanceRule = rule) } },
                                        label = { Text(rule.label) },
                                    )
                                }
                            }
                        }
                        item {
                            Text(stringResource(R.string.od_policy_ot_rule), style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutdoorDutyOtRule.entries.forEach { rule ->
                                    FilterChip(
                                        selected = f.otEligibilityRule == rule,
                                        enabled = canEditPolicy,
                                        onClick = { onUpdatePolicyForm { it.copy(otEligibilityRule = rule) } },
                                        label = { Text(rule.label) },
                                    )
                                }
                            }
                        }
                        item {
                            PolicyToggleRow(stringResource(R.string.od_policy_gps_req), f.requireGpsValidation, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(requireGpsValidation = c) } }
                            PolicyToggleRow(stringResource(R.string.od_policy_selfie_req), f.requireLiveSelfie, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(requireLiveSelfie = c) } }
                            PolicyToggleRow(stringResource(R.string.od_policy_block_mock), f.blockMockLocations, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(blockMockLocations = c) } }
                            PolicyToggleRow(stringResource(R.string.od_policy_sod), f.requireSeparationOfDuties, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(requireSeparationOfDuties = c) } }
                            PolicyToggleRow(stringResource(R.string.od_policy_allow_emergency), f.allowEmergencyRequests, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(allowEmergencyRequests = c) } }
                            PolicyToggleRow(stringResource(R.string.od_policy_allow_backdated), f.allowBackdatedRequests, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(allowBackdatedRequests = c) } }
                            PolicyToggleRow(stringResource(R.string.od_policy_require_doc), f.requireSupportingDocument, canEditPolicy) { c -> onUpdatePolicyForm { it.copy(requireSupportingDocument = c) } }
                        }
                        if (canEditPolicy) {
                            item {
                                Button(
                                    onClick = onSavePolicy,
                                    enabled = !state.isSubmitting,
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("od_save_policy_button"),
                                ) {
                                    Text(stringResource(R.string.od_save_policy))
                                }
                            }
                        }
                    }
                }

                OutdoorDutyWorkspaceTab.REPORTS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!state.access.isAdmin && !state.access.canViewReports) {
                            item { Text(stringResource(R.string.od_report_restricted)) }
                        } else {
                            item {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutdoorDutyReportType.entries.forEach { rt ->
                                        FilterChip(
                                            selected = state.selectedReportType == rt,
                                            onClick = { onSelectReportType(rt) },
                                            label = { Text(rt.label) },
                                            modifier = Modifier.testTag("od_report_chip_${rt.name.lowercase()}"),
                                        )
                                    }
                                }
                            }
                            item {
                                OutlinedButton(
                                    onClick = onExportCsv,
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("od_export_csv_button"),
                                ) {
                                    Text(stringResource(R.string.od_export_csv))
                                }
                            }
                            if (state.reportRows.isEmpty()) {
                                item { Text(stringResource(R.string.od_empty_reports)) }
                            } else {
                                items(state.reportRows, key = { "${state.selectedReportType}_${it.key}" }) { row ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(row.primaryLabel, fontWeight = FontWeight.SemiBold)
                                            if (row.secondaryLabel.isNotBlank()) {
                                                Text(row.secondaryLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text(
                                                listOf(row.metricA, row.metricB, row.statusLabel).filter { it.isNotBlank() }.joinToString(" • "),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                OutdoorDutyWorkspaceTab.AUDIT -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.auditEntries.isEmpty()) {
                            item { Text(stringResource(R.string.od_empty_audit)) }
                        } else {
                            items(state.auditEntries, key = { it.id }) { entry ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(entry.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                        Text(entry.summary, style = MaterialTheme.typography.bodySmall)
                                        Text("${entry.actorLabel} (${entry.actorRole})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    decisionTarget?.let { (req, mode) ->
        AlertDialog(
            onDismissRequest = { decisionTarget = null; decisionRemarks = "" },
            title = {
                Text(
                    when (mode) {
                        OdDecisionMode.VERIFY -> stringResource(R.string.od_action_verify)
                        OdDecisionMode.APPROVE -> stringResource(R.string.od_action_approve)
                        OdDecisionMode.REJECT -> stringResource(R.string.od_action_reject)
                    },
                )
            },
            text = {
                OutlinedTextField(
                    value = decisionRemarks,
                    onValueChange = { decisionRemarks = it },
                    label = { Text(stringResource(R.string.od_remarks_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (mode) {
                            OdDecisionMode.VERIFY -> onHrVerify(req, decisionRemarks)
                            OdDecisionMode.APPROVE -> onAdminApprove(req, decisionRemarks)
                            OdDecisionMode.REJECT -> onReject(req, decisionRemarks)
                        }
                        decisionTarget = null
                        decisionRemarks = ""
                    },
                ) { Text(stringResource(R.string.od_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { decisionTarget = null; decisionRemarks = "" }) {
                    Text(stringResource(R.string.od_close))
                }
            },
        )
    }

    state.csvExportPreview?.let { csv ->
        AlertDialog(
            onDismissRequest = onDismissCsv,
            title = { Text(stringResource(R.string.od_csv_preview_title)) },
            text = {
                Text(csv, style = MaterialTheme.typography.bodySmall)
            },
            confirmButton = {
                TextButton(onClick = onDismissCsv) { Text(stringResource(R.string.od_close)) }
            },
        )
    }

    state.historyTarget?.let { req ->
        AlertDialog(
            onDismissRequest = onDismissHistory,
            title = { Text("${stringResource(R.string.od_history_title)}: ${req.employeeName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.historyEntries.isEmpty()) {
                        Text(stringResource(R.string.od_no_history))
                    } else {
                        state.historyEntries.forEach { h ->
                            Text("${h.action}: ${h.fromStatus} -> ${h.toStatus} (${h.actorLabel})\n${h.remarks}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissHistory) { Text(stringResource(R.string.od_close)) }
            },
        )
    }
}

@Composable
private fun AdminOdRequestCard(
    request: OutdoorDutyRequest,
    canViewEvidence: Boolean,
    canVerify: Boolean,
    canAdminApprove: Boolean,
    canReject: Boolean,
    onVerify: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onMarkIncomplete: () -> Unit,
    onHistory: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("od_admin_request_card_${request.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("${request.employeeName} (${request.employeeCode})", fontWeight = FontWeight.SemiBold)
                Text(request.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text("${request.departmentName.orEmpty()} • ${request.destination}", style = MaterialTheme.typography.bodySmall)
            Text(
                "${request.dutyDateIso} ${request.plannedStartLocal} → ${request.effectiveEndDateIso()} ${request.plannedEndLocal} (${OutdoorDutyManagementPolicy.formatMinutes(request.plannedDurationMinutes)})",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(request.effectivePurpose(), style = MaterialTheme.typography.bodyMedium)
            if (request.hasLeaveConflict) {
                Text("Warning: ${request.leaveConflictNote ?: "Leave conflict"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (request.hasWeeklyOffConflict) {
                Text("Warning: Falls on weekly off.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (request.hasHolidayConflict) {
                Text("Warning: Falls on holiday (${request.holidayConflictName.orEmpty()}).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            request.rosterConflictWarning?.let {
                Text("Roster warning: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
            request.shortageImpactWarning?.let {
                Text("Shortage impact: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (canViewEvidence) {
                Text(
                    "GPS: ±${request.accuracyMeters.toInt()}m • Selfie: ${request.selfieStatus} • Attendance: ${request.attendanceRecordId ?: "Link-Only"} • OT: ${request.linkedOtRequestId ?: "Not auto-eligible"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (request.combinedRiskFlags().isNotEmpty()) {
                Text("Risk Flags: ${request.combinedRiskFlags().joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canVerify) {
                    OutlinedButton(onClick = onVerify, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.od_action_verify))
                    }
                }
                if (canAdminApprove) {
                    Button(onClick = onApprove, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.od_action_approve))
                    }
                }
                if (canReject) {
                    OutlinedButton(onClick = onReject, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.od_action_reject))
                    }
                }
                if (request.isInProgress() && !request.hasEnded()) {
                    OutlinedButton(onClick = onMarkIncomplete, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.od_mark_incomplete))
                    }
                }
                TextButton(onClick = onHistory, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.od_history_title))
                }
            }
        }
    }
}

@Composable
private fun OdKpiCard(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
private fun PolicyToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onToggle)
    }
}
