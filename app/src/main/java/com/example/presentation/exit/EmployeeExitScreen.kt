package com.example.presentation.exit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.models.ExitDocumentType
import com.example.models.ResignationSubmitInput

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeExitScreen(
    state: ExitUiState,
    todayIso: String,
    onBack: () -> Unit,
    onSubmitResignation: (ResignationSubmitInput) -> Unit,
    onRequestWithdrawal: (String, String) -> Unit,
    onSubmitHandover: (String, String, String) -> Unit,
    onSubmitInterview: (com.example.models.EmployeeExitRecord, String, String, Map<String, String>, String) -> Unit,
    onGenerateDoc: (com.example.models.EmployeeExitRecord, ExitDocumentType) -> Unit,
    onClearMessages: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message, state.error) {
        state.message?.let { snackbarHostState.showSnackbar(it); onClearMessages() }
        state.error?.let { snackbarHostState.showSnackbar(it); onClearMessages() }
    }

    val tabs = listOf(
        stringResource(R.string.ex_tab_resignation),
        stringResource(R.string.ex_tab_notice),
        stringResource(R.string.ex_tab_handover),
        stringResource(R.string.ex_tab_assets),
        stringResource(R.string.ex_tab_interview),
        stringResource(R.string.ex_tab_clearance),
        stringResource(R.string.ex_tab_settlement),
        stringResource(R.string.ex_tab_documents),
    )
    var selectedTab by remember { mutableIntStateOf(0) }
    var showApplyDialog by remember { mutableStateOf(false) }
    var withdrawTargetId by remember { mutableStateOf<String?>(null) }
    var handoverTargetId by remember { mutableStateOf<String?>(null) }
    val activeExit = state.exits.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ex_title_employee)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ex_emp_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        stringResource(R.string.ex_notice_spark),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 8.dp,
                modifier = Modifier.testTag("ex_emp_tabs"),
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title) },
                        modifier = Modifier.testTag("ex_emp_tab_$idx"),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (selectedTab) {
                    0 -> {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("My Resignation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Button(
                                    onClick = { showApplyDialog = true },
                                    enabled = state.currentEmployee != null && state.policies.any { it.enabled },
                                    modifier = Modifier.testTag("ex_emp_apply_btn"),
                                ) {
                                    Text(stringResource(R.string.ex_btn_submit_resignation))
                                }
                            }
                        }
                        item {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Attendance & Leave Snapshot", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("Present: ${state.attendanceSnapshot.presentDays} | Absent: ${state.attendanceSnapshot.absentDays} | Half: ${state.attendanceSnapshot.halfDays}")
                                    Text("Pending Corrections: ${state.attendanceSnapshot.pendingRegularizations} | Pending Leaves: ${state.attendanceSnapshot.pendingLeaveRequests}")
                                    Text("Approved OT: ${state.attendanceSnapshot.approvedOtMinutes} min")
                                }
                            }
                        }
                        if (state.applications.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_applications), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(state.applications, key = { it.id }) { app ->
                                Card(modifier = Modifier.fillMaxWidth().testTag("ex_emp_app_${app.id}")) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${app.applicationNumber} • ${app.status}", fontWeight = FontWeight.Bold)
                                        Text("Policy: ${app.policyName} (v${app.policyVersion})")
                                        Text("Resignation: ${app.resignationDateIso} | Proposed LWD: ${app.proposedLastWorkingDateIso}")
                                        if (app.confirmedLastWorkingDateIso.isNotBlank()) {
                                            Text("Confirmed LWD: ${app.confirmedLastWorkingDateIso}", color = MaterialTheme.colorScheme.primary)
                                        }
                                        Text("Reason: ${app.reasonCategory} — ${app.reasonDetail}")
                                        if (app.rejectionRemarks.isNotBlank()) {
                                            Text("Rejection Remarks: ${app.rejectionRemarks}", color = MaterialTheme.colorScheme.error)
                                        }
                                        if (app.parsedStatus().isActiveWorkflow && app.status != "WITHDRAWAL_REQUESTED") {
                                            Spacer(Modifier.height(4.dp))
                                            OutlinedButton(
                                                onClick = { withdrawTargetId = app.id },
                                                modifier = Modifier.testTag("ex_emp_withdraw_${app.id}"),
                                            ) {
                                                Text(stringResource(R.string.ex_btn_withdraw))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (state.noticePeriods.isEmpty()) {
                            item { Text("No active notice period records.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(state.noticePeriods, key = { it.id }) { n ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Status: ${n.status}", fontWeight = FontWeight.Bold)
                                        Text("Start: ${n.startDateIso} | Required: ${n.requiredDays} days")
                                        Text("Served: ${n.servedDays} | Remaining: ${n.remainingDays} | Waived: ${n.waivedDays}")
                                        Text("Expected LWD: ${n.expectedLastWorkingDateIso}")
                                        Text("Confirmed LWD: ${n.confirmedLastWorkingDateIso.ifBlank { "-" }}")
                                        if (n.buyoutApproved) {
                                            Text("Approved Buyout: INR ${n.buyoutAmount} (${n.buyoutFormulaSnapshot})", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (state.handovers.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_handovers), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(state.handovers, key = { it.id }) { t ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${t.title} • ${t.status}", fontWeight = FontWeight.Bold)
                                        if (t.description.isNotBlank()) Text(t.description)
                                        Text("Due: ${t.dueDateIso} | Mandatory: ${if (t.mandatory) "Yes" else "No"}")
                                        if (t.reviewerRemarks.isNotBlank()) Text("Reviewer: ${t.reviewerRemarks}")
                                        if (!t.parsedStatus().isDone) {
                                            OutlinedButton(
                                                onClick = { handoverTargetId = t.id },
                                                modifier = Modifier.testTag("ex_emp_hnd_submit_${t.id}"),
                                            ) {
                                                Icon(Icons.Default.UploadFile, contentDescription = null)
                                                Text(" Submit Handover")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        if (state.assets.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_assets), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(state.assets, key = { it.id }) { a ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${a.assetName} (${a.assetCategory}) • ${a.status}", fontWeight = FontWeight.Bold)
                                        if (a.serialOrTagNumber.isNotBlank()) Text("Tag/Serial: ${a.serialOrTagNumber}")
                                        Text("Due: ${a.returnDueDateIso} | Returned: ${a.returnedDateIso.ifBlank { "-" }}")
                                        if (a.damageOrMissingRemarks.isNotBlank()) {
                                            Text("Remarks: ${a.damageOrMissingRemarks}", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        item {
                            val existing = state.interviews.firstOrNull { it.submitted }
                            if (existing != null) {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Exit Interview Submitted", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Text("Submitted on: ${existing.submittedAtIso}")
                                        Text("Your responses are confidential and restricted to authorized HR/Admin.")
                                    }
                                }
                            } else if (activeExit == null) {
                                Text("Exit interview becomes available once your resignation is approved.")
                            } else {
                                EmployeeExitInterviewForm(
                                    questions = state.interviewConfig?.questions.orEmpty(),
                                    onSubmit = { primary, rec, ans, comments ->
                                        onSubmitInterview(activeExit, primary, rec, ans, comments)
                                    },
                                )
                            }
                        }
                    }

                    5 -> {
                        if (state.clearances.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_clearances), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(state.clearances, key = { it.id }) { c ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${c.departmentName} • ${c.status}", fontWeight = FontWeight.Bold)
                                        Text(c.checklistDescription)
                                        Text("Mandatory: ${if (c.mandatory) "Yes" else "No"} | Dues: INR ${c.pendingFinancialDues}")
                                        if (c.remarks.isNotBlank()) Text("Remarks: ${c.remarks}")
                                    }
                                }
                            }
                        }
                    }

                    6 -> {
                        if (state.settlements.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_settlements), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(state.settlements, key = { it.id }) { st ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${st.settlementNumber} • ${st.status}", fontWeight = FontWeight.Bold)
                                        Text("Total Earnings: ${st.currency} ${st.totalEarnings}")
                                        Text("Total Deductions: ${st.currency} ${st.totalDeductions}")
                                        Text("Net Payable: ${st.currency} ${st.netPayable}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Text("Bank Transfer: ${st.bankTransferStatus}")
                                        if (st.paymentReference.isNotBlank()) Text("Payment Ref: ${st.paymentReference} (${st.paymentDateIso})")
                                    }
                                }
                            }
                        }
                    }

                    7 -> {
                        if (activeExit != null) {
                            item {
                                Text("Generate Local Preview / Official PDFs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            items(state.documents, key = { it.id }) { doc ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(doc.title, fontWeight = FontWeight.Bold)
                                            Text("${doc.documentNumber} • ${doc.issuedDateIso}", style = MaterialTheme.typography.bodySmall)
                                            Text("Storage: ${doc.storageStatus}", style = MaterialTheme.typography.labelSmall)
                                        }
                                        IconButton(onClick = { onGenerateDoc(activeExit, doc.parsedType()) }) {
                                            Icon(Icons.Default.Download, contentDescription = "Share PDF")
                                        }
                                    }
                                }
                            }
                            if (state.documents.isEmpty()) {
                                item { Text(stringResource(R.string.ex_no_documents), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        } else {
                            item { Text(stringResource(R.string.ex_no_documents), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }

    if (showApplyDialog && state.currentEmployee != null) {
        val activePolicies = state.policies.filter { it.enabled }
        var selectedPolicyId by remember { mutableStateOf(activePolicies.firstOrNull()?.id.orEmpty()) }
        var resDate by remember { mutableStateOf(todayIso) }
        var reasonCat by remember { mutableStateOf("Career Growth") }
        var reasonDetail by remember { mutableStateOf("") }
        var remarks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showApplyDialog = false },
            title = { Text("Submit Resignation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    activePolicies.forEach { p ->
                        FilterChip(
                            selected = selectedPolicyId == p.id,
                            onClick = { selectedPolicyId = p.id },
                            label = { Text("${p.name} (${p.standardNoticeValue} ${p.standardNoticeUnit})") },
                        )
                    }
                    OutlinedTextField(value = resDate, onValueChange = { resDate = it }, label = { Text("Resignation Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = reasonCat, onValueChange = { reasonCat = it }, label = { Text("Reason Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = reasonDetail, onValueChange = { reasonDetail = it }, label = { Text("Reason Detail (min 5 chars)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Additional Remarks") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitResignation(
                            ResignationSubmitInput(
                                employeeId = state.currentEmployee.id,
                                policyId = selectedPolicyId,
                                resignationDateIso = resDate,
                                reasonCategory = reasonCat,
                                reasonDetail = reasonDetail,
                                employeeRemarks = remarks,
                            ),
                        )
                        showApplyDialog = false
                    },
                    modifier = Modifier.testTag("ex_emp_apply_confirm"),
                ) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showApplyDialog = false }) { Text("Cancel") } },
        )
    }

    withdrawTargetId?.let { targetId ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { withdrawTargetId = null },
            title = { Text("Request Withdrawal") },
            text = {
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Mandatory Withdrawal Reason") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = { onRequestWithdrawal(targetId, reason); withdrawTargetId = null }) { Text("Submit Request") }
            },
            dismissButton = { TextButton(onClick = { withdrawTargetId = null }) { Text("Cancel") } },
        )
    }

    handoverTargetId?.let { taskId ->
        var note by remember { mutableStateOf("") }
        var meta by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { handoverTargetId = null },
            title = { Text("Submit Handover") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Handover Notes") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = meta, onValueChange = { meta = it }, label = { Text("Attachment Metadata Name (PENDING_STORAGE)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onSubmitHandover(taskId, note, meta); handoverTargetId = null }) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { handoverTargetId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun EmployeeExitInterviewForm(
    questions: List<String>,
    onSubmit: (String, String, Map<String, String>, String) -> Unit,
) {
    var primaryReason by remember { mutableStateOf("") }
    var recommend by remember { mutableStateOf("Yes") }
    var comments by remember { mutableStateOf("") }
    val answers = remember { mutableStateMapOf<String, String>() }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Confidential Exit Interview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Responses are strictly restricted to authorized HR/Admin.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(value = primaryReason, onValueChange = { primaryReason = it }, label = { Text("Primary Reason for Leaving") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = recommend, onValueChange = { recommend = it }, label = { Text("Would Recommend? (Yes/No/Maybe)") }, modifier = Modifier.fillMaxWidth())
            questions.forEach { q ->
                OutlinedTextField(
                    value = answers[q].orEmpty(),
                    onValueChange = { answers[q] = it },
                    label = { Text(q) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(value = comments, onValueChange = { comments = it }, label = { Text("Confidential Comments") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { onSubmit(primaryReason, recommend, answers.toMap(), comments) },
                modifier = Modifier.testTag("ex_emp_interview_submit"),
            ) { Text("Submit Exit Interview") }
        }
    }
}
