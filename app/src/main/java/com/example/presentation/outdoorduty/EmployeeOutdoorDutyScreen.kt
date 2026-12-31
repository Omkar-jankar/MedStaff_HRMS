package com.example.presentation.outdoorduty

import android.Manifest
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.OutdoorDutyManagementPolicy
import com.example.models.OutdoorDutyEmployeeTab
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyRequestFormInput
import com.example.models.OutdoorDutyWorkflowStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeOutdoorDutyScreen(
    state: OutdoorDutyUiState,
    onSelectTab: (OutdoorDutyEmployeeTab) -> Unit,
    onUpdateForm: ((OutdoorDutyRequestFormInput) -> OutdoorDutyRequestFormInput) -> Unit,
    onCaptureGps: () -> Unit,
    onCaptureSelfie: (SelfieCapturePurpose, OutdoorDutyRequest?) -> Unit,
    onSubmitRequest: () -> Unit,
    onStartDuty: (OutdoorDutyRequest) -> Unit,
    onEndDuty: (OutdoorDutyRequest) -> Unit,
    onCancelRequest: (OutdoorDutyRequest, String) -> Unit,
    onOpenHistory: (OutdoorDutyRequest) -> Unit,
    onDismissHistory: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current
    var cancelTarget by remember { mutableStateOf<OutdoorDutyRequest?>(null) }
    var cancelReason by remember { mutableStateOf("") }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) onCaptureGps()
    }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            var name = "supporting_doc"
            var size: Long? = null
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) name = cursor.getString(nIdx) ?: name
                    if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
                }
            }
            onUpdateForm {
                it.copy(
                    supportingDocName = name,
                    supportingDocMimeType = mime,
                    supportingDocSizeBytes = size,
                )
            }
        }
    }

    val requestLocation: () -> Unit = {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.od_emp_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClicked,
                        modifier = Modifier.testTag("od_emp_back_button"),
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
                .widthIn(max = 720.dp)
                .testTag("od_employee_screen"),
        ) {
            val tabs = listOf(
                OutdoorDutyEmployeeTab.DASHBOARD to stringResource(R.string.od_tab_dashboard),
                OutdoorDutyEmployeeTab.NEW_REQUEST to stringResource(R.string.od_tab_new_request),
                OutdoorDutyEmployeeTab.APPROVED to stringResource(R.string.od_tab_approved),
                OutdoorDutyEmployeeTab.ACTIVE_DUTY to stringResource(R.string.od_tab_active),
                OutdoorDutyEmployeeTab.HISTORY to stringResource(R.string.od_tab_history),
            )
            ScrollableTabRow(
                selectedTabIndex = tabs.indexOfFirst { it.first == state.employeeTab }.coerceAtLeast(0),
                edgePadding = 12.dp,
            ) {
                tabs.forEach { (tab, label) ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(label) },
                        modifier = Modifier.testTag("od_emp_tab_${tab.name.lowercase()}"),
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            state.message?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        msg,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            when (state.employeeTab) {
                OutdoorDutyEmployeeTab.DASHBOARD -> {
                    val m = state.metrics
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.od_emp_summary_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        stringResource(R.string.od_emp_summary_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OdMiniStat(stringResource(R.string.od_kpi_pending_hr), m.pendingHrVerification + m.pendingAdminApproval, Modifier.weight(1f))
                                        OdMiniStat(stringResource(R.string.od_kpi_approved), m.approvedDuties, Modifier.weight(1f))
                                        OdMiniStat(stringResource(R.string.od_kpi_active), m.activeDuties, Modifier.weight(1f))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OdMiniStat(stringResource(R.string.od_kpi_completed), m.completedDuties, Modifier.weight(1f))
                                        OdMiniStat(stringResource(R.string.od_kpi_incomplete), m.incompleteDuties, Modifier.weight(1f))
                                        OdMiniStat(stringResource(R.string.od_kpi_rejected), m.rejectedRequests, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        item {
                            Button(
                                onClick = { onSelectTab(OutdoorDutyEmployeeTab.NEW_REQUEST) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("od_new_request_cta"),
                            ) {
                                Text(stringResource(R.string.od_tab_new_request))
                            }
                        }
                        if (state.myPendingRequests.isNotEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.od_pending_section),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            items(state.myPendingRequests, key = { it.id }) { req ->
                                EmployeeOdRequestCard(
                                    request = req,
                                    onHistory = { onOpenHistory(req) },
                                    onCancel = { cancelTarget = req },
                                )
                            }
                        }
                    }
                }

                OutdoorDutyEmployeeTab.NEW_REQUEST -> {
                    val form = state.requestForm
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Text(
                                stringResource(R.string.od_spark_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = form.dutyDateIso,
                                    onValueChange = { v -> onUpdateForm { it.copy(dutyDateIso = v) } },
                                    label = { Text(stringResource(R.string.od_field_start_date)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("od_start_date_input"),
                                )
                                OutlinedTextField(
                                    value = form.endDateIso,
                                    onValueChange = { v -> onUpdateForm { it.copy(endDateIso = v) } },
                                    label = { Text(stringResource(R.string.od_field_end_date)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("od_end_date_input"),
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = form.plannedStartLocal,
                                    onValueChange = { v -> onUpdateForm { it.copy(plannedStartLocal = v) } },
                                    label = { Text(stringResource(R.string.od_field_start_time)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("od_start_time_input"),
                                )
                                OutlinedTextField(
                                    value = form.plannedEndLocal,
                                    onValueChange = { v -> onUpdateForm { it.copy(plannedEndLocal = v) } },
                                    label = { Text(stringResource(R.string.od_field_end_time)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("od_end_time_input"),
                                )
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = form.destination,
                                onValueChange = { v -> onUpdateForm { it.copy(destination = v) } },
                                label = { Text(stringResource(R.string.od_field_destination)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("od_destination_input"),
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = form.destinationAddress,
                                onValueChange = { v -> onUpdateForm { it.copy(destinationAddress = v) } },
                                label = { Text(stringResource(R.string.od_field_address)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = form.purpose,
                                onValueChange = { v -> onUpdateForm { it.copy(purpose = v) } },
                                label = { Text(stringResource(R.string.od_field_purpose)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("od_purpose_input"),
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = form.workDescription,
                                onValueChange = { v -> onUpdateForm { it.copy(workDescription = v) } },
                                label = { Text(stringResource(R.string.od_field_work_desc)) },
                                minLines = 2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("od_work_desc_input"),
                            )
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = form.contactPerson,
                                    onValueChange = { v -> onUpdateForm { it.copy(contactPerson = v) } },
                                    label = { Text(stringResource(R.string.od_field_contact_person)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = form.contactPhone,
                                    onValueChange = { v -> onUpdateForm { it.copy(contactPhone = v) } },
                                    label = { Text(stringResource(R.string.od_field_contact_phone)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = form.expectedLatitudeText,
                                    onValueChange = { v -> onUpdateForm { it.copy(expectedLatitudeText = v) } },
                                    label = { Text(stringResource(R.string.od_field_exp_lat)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = form.expectedLongitudeText,
                                    onValueChange = { v -> onUpdateForm { it.copy(expectedLongitudeText = v) } },
                                    label = { Text(stringResource(R.string.od_field_exp_lng)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(stringResource(R.string.od_field_emergency))
                                Switch(
                                    checked = form.isEmergency,
                                    onCheckedChange = { checked -> onUpdateForm { it.copy(isEmergency = checked) } },
                                )
                            }
                            if (form.isEmergency) {
                                Spacer(Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = form.emergencyReason,
                                    onValueChange = { v -> onUpdateForm { it.copy(emergencyReason = v) } },
                                    label = { Text(stringResource(R.string.od_field_emergency_reason)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = requestLocation,
                                    enabled = !state.isCapturingGps,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("od_capture_gps_button"),
                                ) {
                                    Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (state.capturedLocation != null) stringResource(R.string.od_gps_captured)
                                        else stringResource(R.string.od_capture_gps),
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onCaptureSelfie(SelfieCapturePurpose.REQUEST_SUBMISSION, null) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("od_capture_selfie_button"),
                                ) {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (state.hasRequestSelfie) stringResource(R.string.od_selfie_ready)
                                        else stringResource(R.string.od_capture_selfie),
                                    )
                                }
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { docPickerLauncher.launch(arrayOf("application/pdf", "image/*")) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("od_attach_doc_button"),
                            ) {
                                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    form.supportingDocName?.let { "$it (PENDING_STORAGE)" }
                                        ?: stringResource(R.string.od_attach_doc),
                                )
                            }
                        }
                        item {
                            Button(
                                onClick = onSubmitRequest,
                                enabled = !state.isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("od_submit_request_button"),
                            ) {
                                Text(stringResource(R.string.od_submit_request))
                            }
                        }
                    }
                }

                OutdoorDutyEmployeeTab.APPROVED -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.myApprovedRequests.isEmpty()) {
                            item { Text(stringResource(R.string.od_empty_approved)) }
                        } else {
                            items(state.myApprovedRequests, key = { it.id }) { req ->
                                EmployeeOdRequestCard(
                                    request = req,
                                    gpsReady = state.capturedLocation != null,
                                    selfieReady = state.hasCheckpointSelfie,
                                    onCaptureGps = requestLocation,
                                    onCaptureSelfie = { onCaptureSelfie(SelfieCapturePurpose.START_DUTY, req) },
                                    onStartDuty = { onStartDuty(req) },
                                    onHistory = { onOpenHistory(req) },
                                )
                            }
                        }
                    }
                }

                OutdoorDutyEmployeeTab.ACTIVE_DUTY -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.myActiveRequests.isEmpty()) {
                            item { Text(stringResource(R.string.od_empty_active)) }
                        } else {
                            items(state.myActiveRequests, key = { it.id }) { req ->
                                EmployeeOdRequestCard(
                                    request = req,
                                    gpsReady = state.capturedLocation != null,
                                    selfieReady = state.hasCheckpointSelfie,
                                    onCaptureGps = requestLocation,
                                    onCaptureSelfie = { onCaptureSelfie(SelfieCapturePurpose.END_DUTY, req) },
                                    onEndDuty = { onEndDuty(req) },
                                    onHistory = { onOpenHistory(req) },
                                )
                            }
                        }
                    }
                }

                OutdoorDutyEmployeeTab.HISTORY -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.myHistoryRequests.isEmpty()) {
                            item { Text(stringResource(R.string.od_empty_history)) }
                        } else {
                            items(state.myHistoryRequests, key = { it.id }) { req ->
                                EmployeeOdRequestCard(
                                    request = req,
                                    onHistory = { onOpenHistory(req) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    cancelTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { cancelTarget = null; cancelReason = "" },
            title = { Text(stringResource(R.string.od_cancel_title)) },
            text = {
                OutlinedTextField(
                    value = cancelReason,
                    onValueChange = { cancelReason = it },
                    label = { Text(stringResource(R.string.od_cancel_reason)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCancelRequest(target, cancelReason)
                        cancelTarget = null
                        cancelReason = ""
                    },
                ) { Text(stringResource(R.string.od_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { cancelTarget = null; cancelReason = "" }) {
                    Text(stringResource(R.string.od_close))
                }
            },
        )
    }

    state.historyTarget?.let { req ->
        AlertDialog(
            onDismissRequest = onDismissHistory,
            title = { Text("${stringResource(R.string.od_history_title)}: ${req.destination}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.historyEntries.isEmpty()) {
                        Text(stringResource(R.string.od_no_history))
                    } else {
                        state.historyEntries.forEach { h ->
                            Text(
                                "${h.action}: ${h.fromStatus} -> ${h.toStatus} (${h.actorLabel})${if (h.remarks.isNotBlank()) "\n${h.remarks}" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                            )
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
private fun EmployeeOdRequestCard(
    request: OutdoorDutyRequest,
    gpsReady: Boolean = false,
    selfieReady: Boolean = false,
    onCaptureGps: (() -> Unit)? = null,
    onCaptureSelfie: (() -> Unit)? = null,
    onStartDuty: (() -> Unit)? = null,
    onEndDuty: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onHistory: () -> Unit,
) {
    val wfStatus = OutdoorDutyWorkflowStatus.fromRaw(request.status)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("od_emp_request_card_${request.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(request.destination, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(wfStatus.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                "${request.dutyDateIso} (${request.plannedStartLocal}) → ${request.effectiveEndDateIso()} (${request.plannedEndLocal})" +
                    if (request.overnight) " • Overnight" else "",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(request.effectivePurpose(), style = MaterialTheme.typography.bodyMedium)
            if (request.actualDurationMinutes > 0) {
                Text(
                    "Actual Duration: ${OutdoorDutyManagementPolicy.formatMinutes(request.actualDurationMinutes)} • ${request.completionStatus}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (request.combinedRiskFlags().isNotEmpty()) {
                Text(
                    "Flags: ${request.combinedRiskFlags().joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "Validation: ${request.validationStatus} • Selfie: ${request.selfieStatus}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onCaptureGps != null && onCaptureSelfie != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCaptureGps, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text(if (gpsReady) stringResource(R.string.od_gps_captured) else stringResource(R.string.od_capture_gps))
                    }
                    OutlinedButton(onClick = onCaptureSelfie, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text(if (selfieReady) stringResource(R.string.od_selfie_ready) else stringResource(R.string.od_capture_selfie))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onStartDuty != null) {
                    Button(
                        onClick = onStartDuty,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("od_start_duty_button"),
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.od_start_duty))
                    }
                }
                if (onEndDuty != null) {
                    Button(
                        onClick = onEndDuty,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("od_end_duty_button"),
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.od_end_duty))
                    }
                }
                if (onCancel != null) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.od_cancel))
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
private fun OdMiniStat(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
