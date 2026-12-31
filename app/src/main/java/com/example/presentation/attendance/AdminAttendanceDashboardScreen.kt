package com.example.presentation.attendance

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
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
import com.example.domain.usecase.AttendancePolicy
import com.example.models.AttendanceDashboardFilter
import com.example.models.AttendanceLocationConfig
import com.example.models.AttendanceRecordStatus
import com.example.models.AttendanceValidationStatus
import com.example.models.AttendanceWorkspaceTab
import com.example.models.GpsAttendanceRecord
import com.example.models.OutdoorDutyRequest
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.utils.DateTimeUtils
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAttendanceDashboardScreen(
    state: AttendanceUiState,
    isAdmin: Boolean,
    canManageAttendance: Boolean,
    canManageOutdoorDuty: Boolean,
    onSelectTab: (AttendanceWorkspaceTab) -> Unit,
    onUpdateFilter: (AttendanceDashboardFilter) -> Unit,
    onReviewRecord: (GpsAttendanceRecord, AttendanceRecordStatus, AttendanceValidationStatus, String) -> Unit,
    onReviewOutdoorDuty: (OutdoorDutyRequest, Boolean, String) -> Unit,
    onAddLocation: () -> Unit,
    onEditLocation: (AttendanceLocationConfig) -> Unit,
    onToggleLocationStatus: (AttendanceLocationConfig, Boolean) -> Unit,
    onToggleAuditDialog: (Boolean) -> Unit,
    onExportCsv: () -> Unit,
    onDismissCsv: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var reviewTarget by remember { mutableStateOf<GpsAttendanceRecord?>(null) }
    var outdoorTarget by remember { mutableStateOf<Pair<OutdoorDutyRequest, Boolean>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.att_admin_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("att_admin_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleAuditDialog(true) }, modifier = Modifier.testTag("att_audit_button")) {
                        Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.att_audit_title))
                    }
                    IconButton(onClick = onExportCsv, modifier = Modifier.testTag("att_export_csv_button")) {
                        Icon(Icons.Outlined.Download, contentDescription = stringResource(R.string.att_export_csv))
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
        modifier = Modifier.testTag("att_admin_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = state.workspaceTab.ordinal) {
                AttendanceWorkspaceTab.entries.forEach { tab ->
                    Tab(
                        selected = state.workspaceTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("att_admin_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            when (state.workspaceTab) {
                AttendanceWorkspaceTab.DASHBOARD -> DashboardMetricsTab(state)
                AttendanceWorkspaceTab.RECORDS -> RecordsTab(
                    state = state,
                    canManageAttendance = canManageAttendance,
                    onUpdateFilter = onUpdateFilter,
                    onReviewClicked = { reviewTarget = it },
                )
                AttendanceWorkspaceTab.OUTDOOR_DUTY -> OutdoorDutyApprovalsTab(
                    state = state,
                    canManageOutdoorDuty = canManageOutdoorDuty,
                    onActionClicked = { req, approve -> outdoorTarget = req to approve },
                )
                AttendanceWorkspaceTab.LOCATIONS -> LocationsTab(
                    state = state,
                    isAdmin = isAdmin,
                    onAddLocation = onAddLocation,
                    onEditLocation = onEditLocation,
                    onToggleStatus = onToggleLocationStatus,
                )
            }
        }
    }

    reviewTarget?.let { rec ->
        ReviewAttendanceDialog(
            record = rec,
            onDismiss = { reviewTarget = null },
            onConfirm = { status, valStatus, note ->
                onReviewRecord(rec, status, valStatus, note)
                reviewTarget = null
            },
        )
    }

    outdoorTarget?.let { (req, approve) ->
        ReviewReasonDialog(
            title = if (approve) stringResource(R.string.att_approve_outdoor) else stringResource(R.string.att_reject_outdoor),
            onDismiss = { outdoorTarget = null },
            onConfirm = { note ->
                onReviewOutdoorDuty(req, approve, note)
                outdoorTarget = null
            },
        )
    }

    if (state.showAuditDialog) {
        AlertDialog(
            onDismissRequest = { onToggleAuditDialog(false) },
            title = { Text(stringResource(R.string.att_audit_title)) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.auditEntries.isEmpty()) {
                        item { Text(stringResource(R.string.att_no_audit)) }
                    } else {
                        items(state.auditEntries, key = { it.id }) { e ->
                            Column {
                                Text("${e.action} · ${e.actorLabel}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(e.summary, style = MaterialTheme.typography.bodySmall)
                                Text(DateTimeUtils.formatTimestamp(e.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onToggleAuditDialog(false) }) { Text(stringResource(R.string.stf_close)) }
            },
        )
    }

    state.exportCsvPreview?.let { csv ->
        AlertDialog(
            onDismissRequest = onDismissCsv,
            title = { Text(stringResource(R.string.att_export_csv)) },
            text = {
                Text(csv.take(1600), style = MaterialTheme.typography.labelSmall)
            },
            confirmButton = {
                TextButton(onClick = onDismissCsv) { Text(stringResource(R.string.stf_close)) }
            },
        )
    }
}

@Composable
private fun DashboardMetricsTab(state: AttendanceUiState) {
    val m = state.dashboardMetrics
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricBox(stringResource(R.string.att_metric_total_emp), m.totalEmployees.toString(), Modifier.weight(1f))
                MetricBox(stringResource(R.string.att_metric_present), m.presentToday.toString(), Modifier.weight(1f))
                MetricBox(stringResource(R.string.att_metric_absent), m.absentToday.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricBox(stringResource(R.string.att_metric_late), m.lateToday.toString(), Modifier.weight(1f))
                MetricBox(stringResource(R.string.att_metric_incomplete), m.incompleteToday.toString(), Modifier.weight(1f))
                MetricBox(stringResource(R.string.att_metric_pending_val), m.pendingValidation.toString(), Modifier.weight(1f))
            }
        }
        item {
            MetricBox(stringResource(R.string.att_metric_pending_outdoor), m.pendingOutdoorDuty.toString(), Modifier.fillMaxWidth())
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.att_by_department), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (m.byDepartment.isEmpty()) Text("—", style = MaterialTheme.typography.bodySmall)
                    else m.byDepartment.forEach { (dept, count) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(dept, style = MaterialTheme.typography.bodySmall)
                            Text(count.toString(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.att_by_shift), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (m.byShift.isEmpty()) Text("—", style = MaterialTheme.typography.bodySmall)
                    else m.byShift.forEach { (shift, count) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(shift, style = MaterialTheme.typography.bodySmall)
                            Text(count.toString(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, modifier: Modifier = Modifier) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = NavyPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecordsTab(
    state: AttendanceUiState,
    canManageAttendance: Boolean,
    onUpdateFilter: (AttendanceDashboardFilter) -> Unit,
    onReviewClicked: (GpsAttendanceRecord) -> Unit,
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
                label = { Text(stringResource(R.string.att_search_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("att_search_input"),
            )
        }
        item {
            OutlinedTextField(
                value = state.filter.dateIso,
                onValueChange = { onUpdateFilter(state.filter.copy(dateIso = it)) },
                label = { Text(stringResource(R.string.att_filter_date)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.filteredRecords.isEmpty()) {
            item {
                FoundationCard {
                    Text(stringResource(R.string.att_empty_records), modifier = Modifier.padding(20.dp))
                }
            }
        } else {
            items(state.filteredRecords, key = { it.id }) { r ->
                val st = r.parsedAttendanceStatus()
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${r.employeeName} (${r.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("${r.effectiveDateIso()} · ${r.shiftName ?: "No Shift"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPillCustom(label = st.name, containerColor = statusBg(st), contentColor = statusFg(st))
                        }
                        Text(
                            text = "GPS In: ${r.checkInDistance?.let { String.format(Locale.US, "%.1fm", it) } ?: "—"} · Selfie: ${r.checkInSelfieStatus} · Worked: ${AttendancePolicy.formatDuration(r.workingMinutes)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Validation: ${r.parsedValidationStatus().name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (r.checkInRiskFlags.isNotEmpty() || r.checkOutRiskFlags.isNotEmpty()) {
                            Text(
                                text = "Risk Flags: ${(r.checkInRiskFlags + r.checkOutRiskFlags).distinct().joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusErrorFg,
                            )
                        }
                        if (canManageAttendance) {
                            OutlinedButton(
                                onClick = { onReviewClicked(r) },
                                modifier = Modifier.height(48.dp).testTag("att_review_button_${r.id}"),
                            ) {
                                Text(stringResource(R.string.att_review_action))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutdoorDutyApprovalsTab(
    state: AttendanceUiState,
    canManageOutdoorDuty: Boolean,
    onActionClicked: (OutdoorDutyRequest, Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.outdoorDutyRequests.isEmpty()) {
            item {
                FoundationCard {
                    Text(stringResource(R.string.att_empty_outdoor), modifier = Modifier.padding(20.dp))
                }
            }
        } else {
            items(state.outdoorDutyRequests, key = { it.id }) { req ->
                val isSelf = req.employeeUserId == state.access.uid
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${req.employeeName} · ${req.dutyDateIso}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(label = req.status, containerColor = StatusReadyBg, contentColor = StatusReadyFg)
                        }
                        Text("${req.destination} (${req.plannedStartLocal}–${req.plannedEndLocal})", style = MaterialTheme.typography.bodySmall)
                        Text(req.reason, style = MaterialTheme.typography.bodySmall)
                        Text("GPS ±${req.accuracyMeters.toInt()}m · Selfie: ${req.selfieStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (canManageOutdoorDuty && req.isPending()) {
                            if (isSelf) {
                                Text(stringResource(R.string.att_self_approval_blocked), style = MaterialTheme.typography.labelSmall, color = StatusErrorFg)
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onActionClicked(req, true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        modifier = Modifier.height(48.dp),
                                    ) { Text(stringResource(R.string.stf_approve)) }
                                    OutlinedButton(
                                        onClick = { onActionClicked(req, false) },
                                        modifier = Modifier.height(48.dp),
                                    ) { Text(stringResource(R.string.stf_reject)) }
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
private fun LocationsTab(
    state: AttendanceUiState,
    isAdmin: Boolean,
    onAddLocation: () -> Unit,
    onEditLocation: (AttendanceLocationConfig) -> Unit,
    onToggleStatus: (AttendanceLocationConfig, Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (isAdmin) {
            item {
                Button(
                    onClick = onAddLocation,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("att_add_location_button"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.att_loc_add_title))
                }
            }
        } else {
            item {
                FoundationCard {
                    Text(
                        text = stringResource(R.string.att_loc_admin_only_note),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
        if (state.locations.isEmpty()) {
            item {
                FoundationCard {
                    Text(stringResource(R.string.att_location_not_configured), modifier = Modifier.padding(20.dp))
                }
            }
        } else {
            items(state.locations, key = { it.id }) { loc ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(loc.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(
                                label = loc.status,
                                containerColor = if (loc.active) StatusVerifiedBg else StatusErrorBg,
                                contentColor = if (loc.active) StatusVerifiedFg else StatusErrorFg,
                            )
                        }
                        Text(
                            text = "GPS: ${String.format(Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude)} · Radius: ${loc.geofenceRadiusMeters}m",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Max Accuracy: ${loc.maxAccuracyMeters}m · Max Age: ${loc.maxLocationAgeSeconds}s · Live Selfie: ${loc.requireLiveSelfie}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isAdmin) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onEditLocation(loc) }, modifier = Modifier.height(48.dp)) {
                                    Text(stringResource(R.string.stf_edit))
                                }
                                OutlinedButton(
                                    onClick = { onToggleStatus(loc, !loc.active) },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Text(stringResource(if (loc.active) R.string.stf_deactivate else R.string.stf_activate))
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
private fun ReviewAttendanceDialog(
    record: GpsAttendanceRecord,
    onDismiss: () -> Unit,
    onConfirm: (AttendanceRecordStatus, AttendanceValidationStatus, String) -> Unit,
) {
    var note by remember { mutableStateOf("") }
    var selectedStatus by remember {
        mutableStateOf(
            record.suggestedPolicyStatus?.let { AttendanceRecordStatus.fromRaw(it) }
                ?: AttendanceRecordStatus.PRESENT,
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${record.employeeName} · ${record.effectiveDateIso()}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.att_review_dialog_subtitle), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        AttendanceRecordStatus.PRESENT,
                        AttendanceRecordStatus.LATE,
                        AttendanceRecordStatus.HALF_DAY,
                        AttendanceRecordStatus.REJECTED,
                    ).forEach { st ->
                        TextButton(onClick = { selectedStatus = st }) {
                            Text(
                                text = st.label,
                                fontWeight = if (selectedStatus == st) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.stf_reason_required)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val vs = if (selectedStatus == AttendanceRecordStatus.REJECTED) {
                        AttendanceValidationStatus.REJECTED
                    } else {
                        AttendanceValidationStatus.VALIDATED_BY_ADMIN
                    }
                    onConfirm(selectedStatus, vs, note)
                },
                enabled = note.trim().length >= 3,
            ) { Text(stringResource(R.string.stf_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.stf_cancel)) } },
    )
}

@Composable
private fun ReviewReasonDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.stf_reason_required)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(note) }, enabled = note.trim().length >= 3) {
                Text(stringResource(R.string.stf_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.stf_cancel)) } },
    )
}
