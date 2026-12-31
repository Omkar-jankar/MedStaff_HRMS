package com.example.presentation.overtime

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
import com.example.domain.usecase.OvertimeManagementPolicy
import com.example.models.OvertimeApplication
import com.example.models.OvertimeApplicationFormInput
import com.example.models.OvertimeEmployeeTab
import com.example.models.OvertimeRequestStatus
import com.example.models.SupportingDocStatus
import com.example.models.SupportingDocumentMeta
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
fun EmployeeOvertimeScreen(
    state: OvertimeUiState,
    onSelectTab: (OvertimeEmployeeTab) -> Unit,
    onUpdateForm: ((OvertimeApplicationFormInput) -> OvertimeApplicationFormInput) -> Unit,
    onSubmit: () -> Unit,
    onCancel: (OvertimeApplication, String) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current
    var cancelTarget by remember { mutableStateOf<OvertimeApplication?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onUpdateForm { it.copy(supportingDocument = readOtDocMeta(context, uri, "OT_PHOTO")) }
    }
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onUpdateForm { it.copy(supportingDocument = readOtDocMeta(context, uri, "OT_DOC")) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ot_emp_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("ot_emp_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyPrimary, titleContentColor = PureWhite, navigationIconContentColor = PureWhite),
            )
        },
        modifier = Modifier.testTag("ot_employee_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryScrollableTabRow(selectedTabIndex = state.employeeTab.ordinal, edgePadding = 8.dp) {
                OvertimeEmployeeTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("ot_emp_tab_${tab.name.lowercase()}"),
                    )
                }
            }
            when (state.employeeTab) {
                OvertimeEmployeeTab.DASHBOARD -> EmployeeOtDashboardTab(state, onRequestClick = { onSelectTab(OvertimeEmployeeTab.REQUEST) })
                OvertimeEmployeeTab.REQUEST -> EmployeeOtRequestTab(
                    state = state,
                    onUpdateForm = onUpdateForm,
                    onPickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onPickDoc = { docPicker.launch(arrayOf("application/pdf", "image/*")) },
                    onSubmit = onSubmit,
                )
                OvertimeEmployeeTab.ASSIGNED -> EmployeeOtAssignedTab(state)
                OvertimeEmployeeTab.HISTORY -> EmployeeOtHistoryTab(
                    requests = state.myRequests,
                    currency = state.config.currencyCode,
                    showAmount = state.config.allowEmployeeViewAmount,
                    allowCancel = state.config.allowEmployeeCancelPending,
                    onCancelClick = { cancelTarget = it },
                )
            }
        }
    }

    cancelTarget?.let { req ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text(stringResource(R.string.ot_cancel_request)) },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(stringResource(R.string.ot_reason_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("ot_emp_cancel_reason"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCancel(req, reason)
                        cancelTarget = null
                    },
                    modifier = Modifier.testTag("ot_emp_cancel_confirm"),
                ) { Text(stringResource(R.string.stf_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { cancelTarget = null }) { Text(stringResource(R.string.stf_cancel)) }
            },
        )
    }
}

@Composable
private fun EmployeeOtDashboardTab(state: OvertimeUiState, onRequestClick: () -> Unit) {
    val monthApproved = state.myRequests.filter { it.otDate.startsWith(state.monthPrefix) && it.parsedStatus().isPayrollEligible() }
    val approvedMin = monthApproved.sumOf { it.approvedMinutes.toLong() }
    val pending = state.myRequests.count { it.parsedStatus().isPendingReview() }
    val rejected = state.myRequests.count { it.parsedStatus() == OvertimeRequestStatus.REJECTED }
    val amountPaise = monthApproved.sumOf { it.calculatedAmountPaise }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(stringResource(R.string.ot_spark_notice), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                }
            }
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ot_hours_this_month), style = MaterialTheme.typography.labelLarge)
                    Text(OvertimeManagementPolicy.formatMinutesLong(approvedMin), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = NavyPrimary)
                    if (state.config.allowEmployeeViewAmount) {
                        Text("${stringResource(R.string.ot_amount_label)}: ${OvertimeManagementPolicy.formatPaise(amountPaise, state.config.currencyCode)}", color = MedicalTeal, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text(stringResource(R.string.ot_amount_restricted), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = onRequestClick,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ot_emp_request_cta"),
                    ) { Text(stringResource(R.string.ot_request_action)) }
                }
            }
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OtStatCard(Modifier.weight(1f), stringResource(R.string.lv_pending), pending.toString())
                OtStatCard(Modifier.weight(1f), stringResource(R.string.lv_approved), monthApproved.size.toString())
                OtStatCard(Modifier.weight(1f), stringResource(R.string.lv_rejected), rejected.toString())
            }
        }
        item {
            Text(stringResource(R.string.ot_upcoming_assigned), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        val upcoming = state.myAssignments.filter { it.otDate >= state.todayIso && it.status != "CANCELLED" }
        if (upcoming.isEmpty()) {
            item { Text(stringResource(R.string.ot_empty_assignments), style = MaterialTheme.typography.bodySmall) }
        } else {
            items(upcoming, key = { it.id }) { a ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("${a.otDate} • ${a.startTime}–${a.endTime}", fontWeight = FontWeight.SemiBold)
                        Text("${a.otCategory} • ${a.reason}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmployeeOtRequestTab(
    state: OvertimeUiState,
    onUpdateForm: ((OvertimeApplicationFormInput) -> OvertimeApplicationFormInput) -> Unit,
    onPickPhoto: () -> Unit,
    onPickDoc: () -> Unit,
    onSubmit: () -> Unit,
) {
    val dayClass = state.liveDayClassification
    val calc = state.liveCalculation
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("ot_emp_request_list"),
    ) {
        item {
            OutlinedTextField(
                value = state.appForm.otDate,
                onValueChange = { v -> onUpdateForm { it.copy(otDate = v) } },
                label = { Text(stringResource(R.string.ot_date_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ot_date_input"),
            )
        }
        item {
            FoundationCard(modifier = Modifier.testTag("ot_category_card")) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${dayClass.category.label} — ${dayClass.detail}", fontWeight = FontWeight.SemiBold, color = MedicalTeal)
                    if (state.liveLeaveConflict) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarningFg)
                            Text(stringResource(R.string.ot_leave_conflict_warning), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                        }
                    }
                }
            }
        }
        if (state.shifts.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.shifts.filter { it.active }, key = { it.id }) { s ->
                        FilterChip(
                            selected = state.appForm.shiftId == s.id,
                            onClick = { onUpdateForm { f -> f.copy(shiftId = s.id) } },
                            label = { Text("${s.shiftCode} (${s.startTimeLocal}-${s.endTimeLocal})") },
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.appForm.startTime,
                    onValueChange = { v -> onUpdateForm { it.copy(startTime = v) } },
                    label = { Text(stringResource(R.string.ot_start_time)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("ot_start_input"),
                )
                OutlinedTextField(
                    value = state.appForm.endTime,
                    onValueChange = { v -> onUpdateForm { it.copy(endTime = v) } },
                    label = { Text(stringResource(R.string.ot_end_time)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("ot_end_input"),
                )
            }
        }
        item {
            OutlinedTextField(
                value = state.appForm.unpaidBreakMinutes,
                onValueChange = { v -> onUpdateForm { it.copy(unpaidBreakMinutes = v) } },
                label = { Text(stringResource(R.string.ot_unpaid_break_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ot_break_input"),
            )
        }
        item {
            OutlinedTextField(
                value = state.appForm.reason,
                onValueChange = { v -> onUpdateForm { it.copy(reason = v) } },
                label = { Text(stringResource(R.string.ot_reason_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ot_reason_input"),
            )
        }
        item {
            OutlinedTextField(
                value = state.appForm.workDescription,
                onValueChange = { v -> onUpdateForm { it.copy(workDescription = v) } },
                label = { Text(stringResource(R.string.ot_work_desc_label)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("ot_desc_input"),
            )
        }
        item {
            FoundationCard(modifier = Modifier.testTag("ot_doc_card")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.lv_supporting_doc), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f).height(48.dp).testTag("ot_pick_photo")) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.acr_pick_photo))
                        }
                        OutlinedButton(onClick = onPickDoc, modifier = Modifier.weight(1f).height(48.dp).testTag("ot_pick_doc")) {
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
        if (calc != null) {
            item {
                FoundationCard(modifier = Modifier.testTag("ot_calc_card")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.ot_calc_preview_title), fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                        calc.error?.let { Text(it, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall) }
                        Text(calc.breakdown, style = MaterialTheme.typography.bodySmall)
                        if (state.config.allowEmployeeViewAmount) {
                            Text(OvertimeManagementPolicy.formatPaise(calc.amountPaise, calc.currency), fontWeight = FontWeight.Bold, color = MedicalTeal)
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
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ot_submit_button"),
            ) { Text(stringResource(R.string.ot_submit_request)) }
        }
    }
}

@Composable
private fun EmployeeOtAssignedTab(state: OvertimeUiState) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.myAssignments.isEmpty()) {
            item { Text(stringResource(R.string.ot_empty_assignments), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(state.myAssignments, key = { it.id }) { a ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${a.otDate} • ${a.startTime}–${a.endTime} (${OvertimeManagementPolicy.formatMinutes(a.plannedMinutes)})", fontWeight = FontWeight.SemiBold)
                        Text("${a.otCategory} • ${a.reason}", style = MaterialTheme.typography.bodySmall)
                        if (a.leaveConflictWarning || a.weeklyOffWarning || a.holidayWarning) {
                            Text("Warnings: ${listOfNotNull("Leave".takeIf { a.leaveConflictWarning }, "Weekly Off".takeIf { a.weeklyOffWarning }, "Holiday".takeIf { a.holidayWarning }).joinToString(", ")}", color = StatusWarningFg, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmployeeOtHistoryTab(
    requests: List<OvertimeApplication>,
    currency: String,
    showAmount: Boolean,
    allowCancel: Boolean,
    onCancelClick: (OvertimeApplication) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("ot_emp_history_list")) {
        if (requests.isEmpty()) {
            item { Text(stringResource(R.string.ot_empty_requests), style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(requests, key = { it.id }) { req ->
                val st = req.parsedStatus()
                val (bg, fg) = when (st) {
                    OvertimeRequestStatus.APPROVED, OvertimeRequestStatus.COMPLETED -> StatusVerifiedBg to StatusVerifiedFg
                    OvertimeRequestStatus.REJECTED, OvertimeRequestStatus.CANCELLED -> StatusErrorBg to StatusErrorFg
                    else -> StatusWarningBg to StatusWarningFg
                }
                FoundationCard(modifier = Modifier.testTag("ot_emp_req_${req.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${req.otDate} • ${OvertimeManagementPolicy.formatMinutes(req.requestedMinutes)}", fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(st.label, bg, fg)
                        }
                        Text("${req.otCategory} • Evidence: ${req.evidenceStatus}", style = MaterialTheme.typography.bodySmall)
                        if (showAmount && st.isPayrollEligible()) {
                            Text("Approved: ${OvertimeManagementPolicy.formatMinutes(req.approvedMinutes)} • ${OvertimeManagementPolicy.formatPaise(req.calculatedAmountPaise, currency)}", color = MedicalTeal, style = MaterialTheme.typography.bodySmall)
                        }
                        req.adminRemarks?.takeIf { it.isNotBlank() }?.let {
                            Text("Remarks: $it", style = MaterialTheme.typography.bodySmall)
                        }
                        if (allowCancel && st.isPendingReview()) {
                            OutlinedButton(onClick = { onCancelClick(req) }, modifier = Modifier.height(48.dp)) {
                                Text(stringResource(R.string.ot_cancel_request))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OtStatCard(modifier: Modifier, label: String, value: String) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NavyPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun readOtDocMeta(context: Context, uri: Uri, category: String): SupportingDocumentMeta {
    var name = "attachment"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
        if (c.moveToFirst()) {
            if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
            if (sizeIdx >= 0) size = c.getLong(sizeIdx)
        }
    }
    return SupportingDocumentMeta(
        fileName = name,
        mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream",
        fileSizeBytes = size,
        category = category,
        storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
    )
}
