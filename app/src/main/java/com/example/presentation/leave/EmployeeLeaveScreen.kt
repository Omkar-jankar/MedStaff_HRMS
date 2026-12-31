package com.example.presentation.leave

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.LeaveApplicationFormInput
import com.example.models.LeaveEmployeeTab
import com.example.models.LeaveHalfDayType
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.SupportingDocStatus
import com.example.models.SupportingDocumentMeta
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeLeaveScreen(
    state: LeaveUiState,
    onSelectTab: (LeaveEmployeeTab) -> Unit,
    onUpdateForm: ((LeaveApplicationFormInput) -> LeaveApplicationFormInput) -> Unit,
    onSubmit: () -> Unit,
    onCancel: (LeaveApplication, String) -> Unit,
    onWithdraw: (LeaveApplication, String) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current
    var reasonDialog by remember { mutableStateOf<Pair<LeaveApplication, String>?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            onUpdateForm { it.copy(supportingDocument = readDocMeta(context, uri, "SUPPORTING_PHOTO")) }
        }
    }
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onUpdateForm { it.copy(supportingDocument = readDocMeta(context, uri, "SUPPORTING_DOC")) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.lv_emp_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("lv_emp_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyPrimary, titleContentColor = PureWhite, navigationIconContentColor = PureWhite),
            )
        },
        modifier = Modifier.testTag("lv_employee_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = state.employeeTab.ordinal, edgePadding = 8.dp) {
                LeaveEmployeeTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("lv_emp_tab_${tab.name.lowercase()}"),
                    )
                }
            }
            when (state.employeeTab) {
                LeaveEmployeeTab.DASHBOARD -> EmployeeLeaveOverviewTab(state, onApplyClick = { onSelectTab(LeaveEmployeeTab.APPLY) })
                LeaveEmployeeTab.APPLY -> EmployeeLeaveApplyTab(
                    state = state,
                    onUpdateForm = onUpdateForm,
                    onPickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onPickDoc = { docPicker.launch(arrayOf("application/pdf", "image/*")) },
                    onSubmit = onSubmit,
                )
                LeaveEmployeeTab.TRACK -> EmployeeLeaveTrackTab(
                    requests = state.myRequests,
                    allowCancel = state.config.allowEmployeeCancelPending,
                    todayIso = state.todayIso,
                    onCancelClick = { reasonDialog = it to "CANCEL" },
                    onWithdrawClick = { reasonDialog = it to "WITHDRAW" },
                )
                LeaveEmployeeTab.POLICIES -> EmployeeLeavePoliciesTab(state)
            }
        }
    }

    reasonDialog?.let { (req, action) ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reasonDialog = null },
            title = { Text(if (action == "CANCEL") stringResource(R.string.lv_cancel_request) else stringResource(R.string.lv_request_withdrawal)) },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(stringResource(R.string.lv_reason_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("lv_emp_dialog_reason"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (action == "CANCEL") onCancel(req, reason) else onWithdraw(req, reason)
                        reasonDialog = null
                    },
                    modifier = Modifier.testTag("lv_emp_dialog_confirm"),
                ) { Text(stringResource(R.string.stf_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { reasonDialog = null }) { Text(stringResource(R.string.stf_cancel)) }
            },
        )
    }
}

@Composable
private fun EmployeeLeaveOverviewTab(state: LeaveUiState, onApplyClick: () -> Unit) {
    val bal = state.myBalance
    val pending = state.myRequests.count { it.parsedStatus().isPendingReview() }
    val approved = state.myRequests.count { it.parsedStatus() in setOf(LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED) }
    val rejected = state.myRequests.count { it.parsedStatus() == LeaveRequestStatus.REJECTED }
    val upcoming = state.myRequests.filter { it.parsedStatus() == LeaveRequestStatus.APPROVED && it.fromDate >= state.todayIso }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.lv_spark_notice), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                }
            }
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.lv_total_balance), style = MaterialTheme.typography.labelLarge)
                    Text(
                        "${bal?.totalAvailablePaid() ?: 0.0} days",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = NavyPrimary,
                    )
                    if (bal == null || bal.buckets.isEmpty()) {
                        Text(stringResource(R.string.lv_empty_balances), style = MaterialTheme.typography.bodySmall)
                    } else {
                        bal.buckets.values.forEach { b ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${b.leaveTypeName} (${b.leaveCode})", style = MaterialTheme.typography.bodyMedium)
                                Text("${b.computeAvailable()} d", fontWeight = FontWeight.SemiBold, color = MedicalTeal)
                            }
                        }
                    }
                    Button(
                        onClick = onApplyClick,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_emp_apply_cta"),
                    ) { Text(stringResource(R.string.lv_emp_action)) }
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChipCard(Modifier.weight(1f), stringResource(R.string.lv_pending), pending.toString())
                StatChipCard(Modifier.weight(1f), stringResource(R.string.lv_approved), approved.toString())
                StatChipCard(Modifier.weight(1f), stringResource(R.string.lv_rejected), rejected.toString())
            }
        }
        item {
            Text(stringResource(R.string.lv_upcoming_approved), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        if (upcoming.isEmpty()) {
            item { Text(stringResource(R.string.lv_empty_requests), style = MaterialTheme.typography.bodySmall) }
        } else {
            items(upcoming, key = { it.id }) { req ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("${req.leaveCode} • ${req.fromDate} → ${req.toDate}", fontWeight = FontWeight.SemiBold)
                        Text("${req.applicableLeaveDays} day(s) • ${req.parsedHalfDay().label}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmployeeLeaveApplyTab(
    state: LeaveUiState,
    onUpdateForm: ((LeaveApplicationFormInput) -> LeaveApplicationFormInput) -> Unit,
    onPickPhoto: () -> Unit,
    onPickDoc: () -> Unit,
    onSubmit: () -> Unit,
) {
    val activeTypes = state.leaveTypes.filter { it.isActive() }
    val calc = state.liveCalculation
    val conflicts = state.liveRosterConflicts

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("lv_emp_apply_list"),
    ) {
        item {
            Text(stringResource(R.string.lv_select_type), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (activeTypes.isEmpty()) {
                Text(stringResource(R.string.lv_no_types_configured), style = MaterialTheme.typography.bodySmall, color = StatusErrorFg)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(activeTypes, key = { it.id }) { lt ->
                        FilterChip(
                            selected = state.appForm.leaveTypeId == lt.id,
                            onClick = { onUpdateForm { f -> f.copy(leaveTypeId = lt.id) } },
                            label = { Text("${lt.code} - ${lt.name}") },
                            modifier = Modifier.testTag("lv_type_chip_${lt.code.lowercase()}"),
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.appForm.fromDate,
                    onValueChange = { v -> onUpdateForm { it.copy(fromDate = v) } },
                    label = { Text(stringResource(R.string.lv_from_date)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("lv_from_date_input"),
                )
                OutlinedTextField(
                    value = state.appForm.toDate,
                    onValueChange = { v -> onUpdateForm { it.copy(toDate = v) } },
                    label = { Text(stringResource(R.string.lv_to_date)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("lv_to_date_input"),
                )
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LeaveHalfDayType.entries) { h ->
                    FilterChip(
                        selected = state.appForm.halfDayType == h,
                        onClick = { onUpdateForm { f -> f.copy(halfDayType = h) } },
                        label = { Text(h.label) },
                        modifier = Modifier.testTag("lv_halfday_${h.name.lowercase()}"),
                    )
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.lv_emergency_toggle), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = state.appForm.emergency,
                    onCheckedChange = { c -> onUpdateForm { it.copy(emergency = c) } },
                    modifier = Modifier.testTag("lv_emergency_switch"),
                )
            }
        }
        item {
            OutlinedTextField(
                value = state.appForm.reason,
                onValueChange = { v -> onUpdateForm { it.copy(reason = v) } },
                label = { Text(stringResource(R.string.lv_reason_label)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("lv_reason_input"),
            )
        }
        item {
            FoundationCard(modifier = Modifier.testTag("lv_supporting_doc_card")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.lv_supporting_doc), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f).height(48.dp).testTag("lv_pick_photo_button")) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.acr_pick_photo))
                        }
                        OutlinedButton(onClick = onPickDoc, modifier = Modifier.weight(1f).height(48.dp).testTag("lv_pick_doc_button")) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.acr_pick_file))
                        }
                    }
                    val doc = state.appForm.supportingDocument
                    if (doc != null) {
                        Text("${doc.fileName} (${doc.storageStatus})", style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                    } else {
                        Text(stringResource(R.string.lv_supporting_doc_pending_note), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                    }
                }
            }
        }
        if (calc.breakdown.isNotEmpty() || calc.error != null) {
            item {
                FoundationCard(modifier = Modifier.testTag("lv_day_breakdown_card")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.lv_calculated_days, calc.applicableLeaveDays.toString(), calc.totalCalendarDays),
                            fontWeight = FontWeight.SemiBold,
                            color = NavyPrimary,
                        )
                        calc.error?.let { Text(it, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall) }
                        calc.breakdown.forEach { d ->
                            Text("• ${d.dateIso} (${d.weekday}): ${if (d.counted) "${d.dayValue}d" else "0d"} — ${d.note}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (conflicts.isNotEmpty()) {
            item {
                FoundationCard(modifier = Modifier.testTag("lv_roster_conflict_card")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarningFg)
                            Text(stringResource(R.string.lv_roster_conflict_warning, conflicts.size), fontWeight = FontWeight.SemiBold, color = StatusWarningFg)
                        }
                        conflicts.forEach { c ->
                            Text(
                                "• ${c.dateIso} • ${c.shiftName}${if (c.causesShortage) " [SHORTAGE RISK]" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
        item {
            Button(
                onClick = onSubmit,
                enabled = !state.saving,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lv_submit_button"),
            ) { Text(stringResource(R.string.lv_submit_request)) }
        }
    }
}

@Composable
private fun EmployeeLeaveTrackTab(
    requests: List<LeaveApplication>,
    allowCancel: Boolean,
    todayIso: String,
    onCancelClick: (LeaveApplication) -> Unit,
    onWithdrawClick: (LeaveApplication) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("lv_emp_track_list")) {
        if (requests.isEmpty()) {
            item { Text(stringResource(R.string.lv_empty_requests), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(requests, key = { it.id }) { req ->
                val status = req.parsedStatus()
                val (bg, fg) = when (status) {
                    LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED -> StatusVerifiedBg to StatusVerifiedFg
                    LeaveRequestStatus.REJECTED, LeaveRequestStatus.CANCELLED -> StatusErrorBg to StatusErrorFg
                    else -> StatusWarningBg to StatusWarningFg
                }
                FoundationCard(modifier = Modifier.testTag("lv_emp_req_${req.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${req.leaveCode} • ${req.applicableLeaveDays}d", fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(status.label, bg, fg)
                        }
                        Text("${req.fromDate} → ${req.toDate} (${req.parsedHalfDay().label})", style = MaterialTheme.typography.bodySmall)
                        Text(req.reason, style = MaterialTheme.typography.bodySmall)
                        Text("${req.validationStatus} • Doc: ${req.documentStatus}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                        req.hrRemarks?.takeIf { it.isNotBlank() }?.let { Text("HR: $it", style = MaterialTheme.typography.bodySmall) }
                        req.adminRemarks?.takeIf { it.isNotBlank() }?.let { Text("Admin: $it", style = MaterialTheme.typography.bodySmall) }
                        if (allowCancel && status.isPendingReview()) {
                            OutlinedButton(
                                onClick = { onCancelClick(req) },
                                modifier = Modifier.height(48.dp).testTag("lv_cancel_${req.id}"),
                            ) { Text(stringResource(R.string.lv_cancel_request)) }
                        } else if (status == LeaveRequestStatus.APPROVED && req.fromDate > todayIso) {
                            OutlinedButton(
                                onClick = { onWithdrawClick(req) },
                                modifier = Modifier.height(48.dp).testTag("lv_withdraw_${req.id}"),
                            ) { Text(stringResource(R.string.lv_request_withdrawal)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmployeeLeavePoliciesTab(state: LeaveUiState) {
    val active = state.leavePolicies.filter { it.isActive() }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (active.isEmpty()) {
            item { Text(stringResource(R.string.lv_no_policies_configured), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(active, key = { it.id }) { p ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${p.leaveTypeName} (${p.leaveCode})", fontWeight = FontWeight.SemiBold)
                        Text("Annual: ${p.annualEntitlementDays}d • Accrual: ${p.accrualFrequency} • ${if (p.paid) "Paid" else "Unpaid"}", style = MaterialTheme.typography.bodySmall)
                        Text("Notice: ${p.advanceApplicationNoticeDays}d • Max consec: ${p.maxConsecutiveLeaveDays}d • Half-day: ${p.halfDayAllowed}", style = MaterialTheme.typography.bodySmall)
                        Text("Holidays counted: ${p.includeHolidaysInLeaveDays} • Weekly offs counted: ${p.includeWeeklyOffsInLeaveDays}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChipCard(modifier: Modifier, label: String, value: String) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = NavyPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun readDocMeta(context: Context, uri: Uri, category: String): SupportingDocumentMeta {
    var name = "attachment"
    var size = 0L
    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0) name = c.getString(nIdx) ?: name
                if (sIdx >= 0) size = c.getLong(sIdx)
            }
        }
    }
    return SupportingDocumentMeta(
        fileName = name,
        mimeType = mime,
        fileSizeBytes = size,
        category = category,
        storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
    )
}
