package com.example.presentation.staffing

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.StaffingPolicy
import com.example.models.HospitalStaffingConfig
import com.example.models.ReplacementApprovalMode
import com.example.models.ReplacementRequest
import com.example.models.ReplacementRequestStatus
import com.example.models.ShortageAlertStatus
import com.example.models.ShortageSeverity
import com.example.models.StaffShortageAlert
import com.example.models.StaffingRequirement
import com.example.models.StaffingWorkspaceTab

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffingWorkspaceScreen(
    state: StaffingUiState,
    canManageShortage: Boolean,
    canManageReplacements: Boolean,
    isAdmin: Boolean,
    onTabSelected: (StaffingWorkspaceTab) -> Unit,
    onRunDetection: (Int) -> Unit,
    onUpdateFilter: (String?, String?, String, ShortageSeverity?, ShortageAlertStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onCreateRequirement: () -> Unit,
    onEditRequirement: (StaffingRequirement) -> Unit,
    onToggleRequirementStatus: (StaffingRequirement, Boolean) -> Unit,
    onOpenReplacementForm: (StaffShortageAlert?) -> Unit,
    onApproveRequest: (ReplacementRequest, String) -> Unit,
    onRejectRequest: (ReplacementRequest, String) -> Unit,
    onCancelRequest: (ReplacementRequest, String) -> Unit,
    onExecuteReplacement: (ReplacementRequest) -> Unit,
    onOpenHistory: (ReplacementRequest) -> Unit,
    onDismissHistory: () -> Unit,
    onSaveConfig: (HospitalStaffingConfig) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)

    var reasonDialogTarget by remember { mutableStateOf<Pair<ReplacementRequest, String>?>(null) } // "APPROVE"|"REJECT"|"CANCEL"
    var reasonText by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stf_workspace_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("stf_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (canManageShortage && state.activeTab == StaffingWorkspaceTab.ALERTS) {
                        IconButton(
                            onClick = { onRunDetection(7) },
                            enabled = !state.saving,
                            modifier = Modifier.testTag("stf_run_detection_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.stf_run_detection))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            when (state.activeTab) {
                StaffingWorkspaceTab.REQUIREMENTS -> if (canManageShortage) {
                    FloatingActionButton(
                        onClick = onCreateRequirement,
                        modifier = Modifier.testTag("stf_add_requirement_fab"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.stf_add_requirement))
                    }
                }
                StaffingWorkspaceTab.REPLACEMENTS -> if (canManageReplacements) {
                    FloatingActionButton(
                        onClick = { onOpenReplacementForm(null) },
                        modifier = Modifier.testTag("stf_add_replacement_fab"),
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = stringResource(R.string.stf_new_replacement))
                    }
                }
                else -> Unit
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.saving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            SecondaryTabRow(selectedTabIndex = state.activeTab.ordinal) {
                StaffingWorkspaceTab.entries.forEach { tab ->
                    Tab(
                        selected = state.activeTab == tab,
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.testTag("stf_tab_${tab.name.lowercase()}"),
                        text = { Text(tab.label, maxLines = 1) },
                    )
                }
            }

            state.errorMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            when (state.activeTab) {
                StaffingWorkspaceTab.ALERTS -> AlertsTabContent(
                    state = state,
                    canManageShortage = canManageShortage,
                    canManageReplacements = canManageReplacements,
                    onRunDetection = onRunDetection,
                    onUpdateFilter = onUpdateFilter,
                    onClearFilters = onClearFilters,
                    onRequestReplacement = onOpenReplacementForm,
                )
                StaffingWorkspaceTab.REQUIREMENTS -> RequirementsTabContent(
                    requirements = state.requirements,
                    canManageShortage = canManageShortage,
                    onEdit = onEditRequirement,
                    onToggleStatus = onToggleRequirementStatus,
                )
                StaffingWorkspaceTab.REPLACEMENTS -> ReplacementsTabContent(
                    requests = state.requests,
                    state = state,
                    canManageReplacements = canManageReplacements,
                    onApprove = { req ->
                        reasonText = ""
                        reasonDialogTarget = req to "APPROVE"
                    },
                    onReject = { req ->
                        reasonText = ""
                        reasonDialogTarget = req to "REJECT"
                    },
                    onCancel = { req ->
                        reasonText = ""
                        reasonDialogTarget = req to "CANCEL"
                    },
                    onExecute = onExecuteReplacement,
                    onOpenHistory = onOpenHistory,
                )
                StaffingWorkspaceTab.CONFIG -> ConfigTabContent(
                    config = state.config,
                    isAdmin = isAdmin,
                    saving = state.saving,
                    onSaveConfig = onSaveConfig,
                )
            }
        }
    }

    reasonDialogTarget?.let { (req, action) ->
        val requiresReason = action != "APPROVE"
        AlertDialog(
            onDismissRequest = { reasonDialogTarget = null },
            title = {
                Text(
                    when (action) {
                        "APPROVE" -> stringResource(R.string.stf_approve_request)
                        "REJECT" -> stringResource(R.string.stf_reject_request)
                        else -> stringResource(R.string.stf_cancel_request)
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${req.originalEmployeeName} → ${req.replacementEmployeeName} (${req.shiftCode} · ${req.dutyDateIso})")
                    if (req.conflictWarningSummary != null) {
                        Text(
                            text = "Warning: ${req.conflictWarningSummary}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = stringResource(R.string.stf_leave_not_verified),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = reasonText,
                        onValueChange = { reasonText = it },
                        label = { Text(if (requiresReason) stringResource(R.string.stf_reason_required) else stringResource(R.string.stf_remarks_optional)) },
                        modifier = Modifier.fillMaxWidth().testTag("stf_action_reason_input"),
                        minLines = 2,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (action) {
                            "APPROVE" -> onApproveRequest(req, reasonText)
                            "REJECT" -> onRejectRequest(req, reasonText)
                            else -> onCancelRequest(req, reasonText)
                        }
                        reasonDialogTarget = null
                    },
                    enabled = !requiresReason || reasonText.trim().length >= 3,
                    modifier = Modifier.testTag("stf_action_confirm_button"),
                ) {
                    Text(stringResource(R.string.stf_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { reasonDialogTarget = null }) {
                    Text(stringResource(R.string.stf_close))
                }
            },
        )
    }

    if (state.showHistoryDialog) {
        AlertDialog(
            onDismissRequest = onDismissHistory,
            title = { Text(state.historyTitle.ifBlank { stringResource(R.string.stf_history) }) },
            text = {
                if (state.history.isEmpty()) {
                    Text(stringResource(R.string.stf_no_history))
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.history.forEach { entry ->
                            Column {
                                Text(
                                    text = "${entry.action} (${entry.previousStatus} → ${entry.newStatus})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "By ${entry.actorLabel} (${entry.actorRole})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                entry.reason?.let {
                                    Text(text = it, style = MaterialTheme.typography.bodySmall)
                                }
                                HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissHistory, modifier = Modifier.testTag("stf_history_close_button")) {
                    Text(stringResource(R.string.stf_close))
                }
            },
        )
    }
}

@Composable
private fun AlertsTabContent(
    state: StaffingUiState,
    canManageShortage: Boolean,
    canManageReplacements: Boolean,
    onRunDetection: (Int) -> Unit,
    onUpdateFilter: (String?, String?, String, ShortageSeverity?, ShortageAlertStatus?) -> Unit,
    onClearFilters: () -> Unit,
    onRequestReplacement: (StaffShortageAlert?) -> Unit,
) {
    val summary = state.dashboardSummary
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(stringResource(R.string.stf_metric_open), summary.totalAlerts.toString(), Modifier.weight(1f))
                MetricTile(stringResource(R.string.stf_metric_critical), summary.criticalAlerts.toString(), Modifier.weight(1f), highlightError = summary.criticalAlerts > 0)
                MetricTile(stringResource(R.string.stf_metric_pending_rpl), summary.pendingReplacements.toString(), Modifier.weight(1f))
                MetricTile(stringResource(R.string.stf_metric_resolved), summary.resolvedAlerts.toString(), Modifier.weight(1f))
            }
        }

        if (canManageShortage) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onRunDetection(7) },
                        enabled = !state.saving,
                        modifier = Modifier.testTag("stf_detect_7_days_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.stf_scan_7_days))
                    }
                    OutlinedButton(
                        onClick = { onRunDetection(30) },
                        enabled = !state.saving,
                        modifier = Modifier.testTag("stf_detect_30_days_button"),
                    ) {
                        Text(stringResource(R.string.stf_scan_30_days))
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = state.alertFilter.status == ShortageAlertStatus.OPEN,
                    onClick = {
                        val next = if (state.alertFilter.status == ShortageAlertStatus.OPEN) null else ShortageAlertStatus.OPEN
                        onUpdateFilter(state.alertFilter.departmentId, state.alertFilter.shiftId, state.alertFilter.dateIso, state.alertFilter.severity, next)
                    },
                    label = { Text(stringResource(R.string.stf_filter_open)) },
                )
                ShortageSeverity.entries.filter { it != ShortageSeverity.NO_SHORTAGE }.forEach { sev ->
                    FilterChip(
                        selected = state.alertFilter.severity == sev,
                        onClick = {
                            val next = if (state.alertFilter.severity == sev) null else sev
                            onUpdateFilter(state.alertFilter.departmentId, state.alertFilter.shiftId, state.alertFilter.dateIso, next, state.alertFilter.status)
                        },
                        label = { Text(sev.label) },
                    )
                }
                TextButton(onClick = onClearFilters, modifier = Modifier.testTag("stf_clear_filters_button")) {
                    Text(stringResource(R.string.stf_clear))
                }
            }
        }

        if (state.filteredAlerts.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.stf_no_alerts_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.stf_no_alerts_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(state.filteredAlerts, key = { it.id }) { alert ->
                ShortageAlertCard(
                    alert = alert,
                    canManageReplacements = canManageReplacements,
                    onRequestReplacement = { onRequestReplacement(alert) },
                )
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier, highlightError: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (highlightError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (highlightError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlightError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ShortageAlertCard(
    alert: StaffShortageAlert,
    canManageReplacements: Boolean,
    onRequestReplacement: () -> Unit,
) {
    val sev = alert.parsedSeverity()
    val container = when {
        !alert.isOpen() -> MaterialTheme.colorScheme.surfaceContainerLow
        sev == ShortageSeverity.CRITICAL -> MaterialTheme.colorScheme.errorContainer
        sev == ShortageSeverity.HIGH -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("stf_alert_card_${alert.id}"),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (alert.isOpen()) Icons.Filled.Warning else Icons.Filled.CheckCircle,
                        contentDescription = sev.label,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "${alert.departmentName} · ${alert.shiftCode}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(text = "${sev.label} · ${alert.status}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            }
            Text(
                text = "${alert.dutyDateIso} · ${alert.shiftName}${alert.designationName?.let { " · $it" } ?: ""}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = "Assigned ${alert.assignedStaff} / Required ${alert.requiredStaff} (Shortage: ${alert.shortageCount})",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(R.string.stf_leave_not_verified),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (alert.isOpen() && canManageReplacements) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onRequestReplacement,
                    modifier = Modifier.testTag("stf_alert_replace_${alert.id}"),
                ) {
                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.stf_assign_replacement))
                }
            }
        }
    }
}

@Composable
private fun RequirementsTabContent(
    requirements: List<StaffingRequirement>,
    canManageShortage: Boolean,
    onEdit: (StaffingRequirement) -> Unit,
    onToggleStatus: (StaffingRequirement, Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (requirements.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.stf_no_requirements_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.stf_no_requirements_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(requirements, key = { it.id }) { req ->
                Card(modifier = Modifier.fillMaxWidth().testTag("stf_req_card_${req.id}")) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${req.departmentName} · ${req.shiftCode}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(text = req.status, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            text = "Min ${req.minimumRequiredStaff} staff · Priority ${req.priority}${req.designationName?.let { " · $it" } ?: " · All Designations"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Effective: ${req.effectiveFromIso} to ${req.effectiveToIso}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (canManageShortage) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onEdit(req) }, modifier = Modifier.testTag("stf_req_edit_${req.id}")) {
                                    Text(stringResource(R.string.stf_edit))
                                }
                                TextButton(
                                    onClick = { onToggleStatus(req, !req.isActive()) },
                                    modifier = Modifier.testTag("stf_req_toggle_${req.id}"),
                                ) {
                                    Text(if (req.isActive()) stringResource(R.string.stf_deactivate) else stringResource(R.string.stf_activate))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplacementsTabContent(
    requests: List<ReplacementRequest>,
    state: StaffingUiState,
    canManageReplacements: Boolean,
    onApprove: (ReplacementRequest) -> Unit,
    onReject: (ReplacementRequest) -> Unit,
    onCancel: (ReplacementRequest) -> Unit,
    onExecute: (ReplacementRequest) -> Unit,
    onOpenHistory: (ReplacementRequest) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (requests.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.stf_no_replacements_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.stf_no_replacements_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(requests, key = { it.id }) { req ->
                val status = req.parsedStatus()
                val canApprove = canManageReplacements &&
                    StaffingPolicy.canApproveStep(req, state.access.uid, state.access.role, state.access.canManageReplacements, state.config).isValid
                val canExecute = canManageReplacements &&
                    status in setOf(ReplacementRequestStatus.APPROVED, ReplacementRequestStatus.EXECUTION_FAILED)

                Card(modifier = Modifier.fillMaxWidth().testTag("stf_rpl_card_${req.id}")) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${req.originalEmployeeName} → ${req.replacementEmployeeName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(text = status.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                        }
                        Text(
                            text = "${req.shiftCode} (${req.shiftName}) · ${req.dutyDateIso}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(text = "Reason: ${req.replacementReason}", style = MaterialTheme.typography.bodySmall)
                        req.conflictWarningSummary?.let {
                            Text("Conflict warning: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        req.executionError?.let {
                            Text("Execution error: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Text(
                            text = stringResource(R.string.stf_leave_not_verified),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (canApprove) {
                                Button(onClick = { onApprove(req) }, modifier = Modifier.testTag("stf_rpl_approve_${req.id}")) {
                                    Text(stringResource(R.string.stf_approve))
                                }
                            }
                            if (canExecute) {
                                Button(onClick = { onExecute(req) }, modifier = Modifier.testTag("stf_rpl_execute_${req.id}")) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text(if (status == ReplacementRequestStatus.EXECUTION_FAILED) stringResource(R.string.stf_retry) else stringResource(R.string.stf_execute))
                                }
                            }
                            if (canManageReplacements && !req.isTerminal()) {
                                OutlinedButton(onClick = { onReject(req) }, modifier = Modifier.testTag("stf_rpl_reject_${req.id}")) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text(stringResource(R.string.stf_reject))
                                }
                                TextButton(onClick = { onCancel(req) }, modifier = Modifier.testTag("stf_rpl_cancel_${req.id}")) {
                                    Text(stringResource(R.string.stf_cancel))
                                }
                            }
                            IconButton(onClick = { onOpenHistory(req) }, modifier = Modifier.testTag("stf_rpl_history_${req.id}")) {
                                Icon(Icons.Filled.History, contentDescription = stringResource(R.string.stf_history))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigTabContent(
    config: HospitalStaffingConfig,
    isAdmin: Boolean,
    saving: Boolean,
    onSaveConfig: (HospitalStaffingConfig) -> Unit,
) {
    var criticalPct by remember(config) { mutableStateOf(config.criticalShortagePercent.toString()) }
    var highPct by remember(config) { mutableStateOf(config.highShortagePercent.toString()) }
    var mediumPct by remember(config) { mutableStateOf(config.mediumShortagePercent.toString()) }
    var lowPct by remember(config) { mutableStateOf(config.lowShortagePercent.toString()) }
    var mode by remember(config) { mutableStateOf(config.parsedApprovalMode()) }
    var sod by remember(config) { mutableStateOf(config.requireSeparationOfDuties) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.stf_config_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.stf_config_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = criticalPct,
            onValueChange = { criticalPct = it.filter(Char::isDigit) },
            label = { Text(stringResource(R.string.stf_cfg_critical_pct)) },
            enabled = isAdmin,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("stf_cfg_critical_input"),
        )
        OutlinedTextField(
            value = highPct,
            onValueChange = { highPct = it.filter(Char::isDigit) },
            label = { Text(stringResource(R.string.stf_cfg_high_pct)) },
            enabled = isAdmin,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = mediumPct,
            onValueChange = { mediumPct = it.filter(Char::isDigit) },
            label = { Text(stringResource(R.string.stf_cfg_medium_pct)) },
            enabled = isAdmin,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = lowPct,
            onValueChange = { lowPct = it.filter(Char::isDigit) },
            label = { Text(stringResource(R.string.stf_cfg_low_pct)) },
            enabled = isAdmin,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Text(stringResource(R.string.stf_cfg_approval_mode), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReplacementApprovalMode.entries.forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { if (isAdmin) mode = option },
                    enabled = isAdmin,
                    label = { Text(option.label) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.stf_cfg_sod_title), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.stf_cfg_sod_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = sod, onCheckedChange = { if (isAdmin) sod = it }, enabled = isAdmin)
        }

        if (isAdmin) {
            Button(
                onClick = {
                    onSaveConfig(
                        config.copy(
                            criticalShortagePercent = criticalPct.toIntOrNull() ?: 50,
                            highShortagePercent = highPct.toIntOrNull() ?: 30,
                            mediumShortagePercent = mediumPct.toIntOrNull() ?: 15,
                            lowShortagePercent = lowPct.toIntOrNull() ?: 1,
                            approvalMode = mode.name,
                            requireSeparationOfDuties = sod,
                        ),
                    )
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().testTag("stf_cfg_save_button"),
            ) {
                Text(stringResource(R.string.stf_save_config))
            }
        } else {
            Text(
                text = stringResource(R.string.stf_cfg_admin_only_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
