package com.example.presentation.exit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.models.AssetReturnStatus
import com.example.models.ClearanceStatus
import com.example.models.EmployeeExitRecord
import com.example.models.ExitApprovalMode
import com.example.models.ExitDocumentType
import com.example.models.ExitLoanRecoveryRule
import com.example.models.ExitPolicyFormInput
import com.example.models.ExitPolicyStatus
import com.example.models.ExitReportResult
import com.example.models.ExitReportType
import com.example.models.FinalSettlementStatus
import com.example.models.HandoverTaskStatus
import com.example.models.NoticeDayCalculationMode
import com.example.models.NoticePeriodStatus
import com.example.models.NoticePeriodUnit
import com.example.models.ResignationApplication

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdminExitScreen(
    state: ExitUiState,
    todayIso: String,
    canManagePolicy: Boolean,
    canReview: Boolean,
    canApprove: Boolean,
    canManageNotice: Boolean,
    canManageHandover: Boolean,
    canManageAssets: Boolean,
    canManageInterview: Boolean,
    canManageClearance: Boolean,
    canManageSettlement: Boolean,
    canManageDocuments: Boolean,
    canViewReports: Boolean,
    onBack: () -> Unit,
    onSavePolicy: (ExitPolicyFormInput) -> Unit,
    onTogglePolicy: (String, Boolean) -> Unit,
    onSaveInterviewConfig: (Boolean, Boolean, List<String>) -> Unit,
    onHrReview: (String, Boolean, String) -> Unit,
    onAdminDecide: (ResignationApplication, Boolean, String, String) -> Unit,
    onDecideWithdrawal: (String, Boolean, String) -> Unit,
    onUpdateNotice: (com.example.models.NoticePeriodRecord, NoticePeriodStatus, Int, Int, String, Boolean, Boolean, String) -> Unit,
    onAddHandover: (EmployeeExitRecord, String, String, String, String, Boolean) -> Unit,
    onReviewHandover: (String, HandoverTaskStatus, String) -> Unit,
    onAddAsset: (EmployeeExitRecord, String, String, String, String, Boolean) -> Unit,
    onVerifyAsset: (String, AssetReturnStatus, String, String, String) -> Unit,
    onAddClearance: (EmployeeExitRecord, String, String, Boolean) -> Unit,
    onUpdateClearance: (String, ClearanceStatus, String, String) -> Unit,
    onSaveSettlementDraft: (EmployeeExitRecord, String, String, String, String, String, String) -> Unit,
    onTransitionSettlement: (String, FinalSettlementStatus, String, String, String) -> Unit,
    onCompleteExit: (EmployeeExitRecord, String) -> Unit,
    onReinstate: (String, String) -> Unit,
    onGenerateDoc: (EmployeeExitRecord, ExitDocumentType) -> Unit,
    onGenerateReport: (ExitReportType) -> Unit,
    onExportCsv: (ExitReportResult) -> Unit,
    onExportPdf: (ExitReportResult) -> Unit,
    onSearchChange: (String) -> Unit,
    onClearMessages: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message, state.error) {
        state.message?.let { snackbarHostState.showSnackbar(it); onClearMessages() }
        state.error?.let { snackbarHostState.showSnackbar(it); onClearMessages() }
    }

    val tabs = listOf(
        stringResource(R.string.ex_tab_applications),
        stringResource(R.string.ex_tab_notice),
        stringResource(R.string.ex_tab_handover),
        stringResource(R.string.ex_tab_assets),
        stringResource(R.string.ex_tab_interview),
        stringResource(R.string.ex_tab_clearance),
        stringResource(R.string.ex_tab_settlement),
        stringResource(R.string.ex_tab_reports),
        stringResource(R.string.ex_tab_audit),
    )
    var selectedTab by remember { mutableIntStateOf(0) }
    var showPolicyDialog by remember { mutableStateOf(false) }
    var showInterviewCfgDialog by remember { mutableStateOf(false) }
    var decisionApp by remember { mutableStateOf<Pair<ResignationApplication, Boolean>?>(null) }
    var settlementExit by remember { mutableStateOf<EmployeeExitRecord?>(null) }
    var completeTargetExit by remember { mutableStateOf<EmployeeExitRecord?>(null) }
    var reinstateTargetExitId by remember { mutableStateOf<String?>(null) }
    var addHandoverExit by remember { mutableStateOf<EmployeeExitRecord?>(null) }
    var addAssetExit by remember { mutableStateOf<EmployeeExitRecord?>(null) }
    var addClearanceExit by remember { mutableStateOf<EmployeeExitRecord?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ex_title_admin)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ex_admin_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (canManagePolicy) {
                        IconButton(onClick = { showPolicyDialog = true }, modifier = Modifier.testTag("ex_admin_policy_btn")) {
                            Icon(Icons.Default.Add, contentDescription = "New Resignation Policy")
                        }
                    }
                    if (canManageInterview) {
                        IconButton(onClick = { showInterviewCfgDialog = true }, modifier = Modifier.testTag("ex_admin_int_cfg_btn")) {
                            Icon(Icons.Default.Settings, contentDescription = "Exit Interview Config")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(modifier = Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(stringResource(R.string.ex_notice_spark), style = MaterialTheme.typography.bodySmall)
                }
            }

            // 10 KPI cards
            val kpi = state.kpis
            val kpiItems = listOf(
                "Active Resig." to kpi.activeResignations,
                "Pending HR" to kpi.pendingHrReview,
                "Pending Admin" to kpi.pendingAdminApproval,
                "In Notice" to kpi.employeesInNoticePeriod,
                "Next 30 Days" to kpi.upcomingExitsNext30Days,
                "Pend. Handover" to kpi.pendingHandoverTasks,
                "Pend. Assets" to kpi.pendingAssetReturns,
                "Pend. No-Dues" to kpi.pendingNoDuesClearances,
                "Pend. F&F" to kpi.pendingFinalSettlements,
                "Completed" to kpi.completedExits,
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("ex_admin_kpis"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(kpiItems) { (label, value) ->
                    Card(modifier = Modifier.widthIn(min = 104.dp)) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp, modifier = Modifier.testTag("ex_admin_tabs")) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(title) },
                        modifier = Modifier.testTag("ex_admin_tab_$idx"),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (selectedTab) {
                    0 -> {
                        item {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchChange,
                                label = { Text("Search employee / application #") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (canManagePolicy) {
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Policies (${state.policies.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    OutlinedButton(onClick = { showPolicyDialog = true }) { Text(stringResource(R.string.ex_btn_new_policy)) }
                                }
                            }
                            items(state.policies, key = { "pol_${it.id}" }) { p ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${p.policyCode} — ${p.name} (v${p.version})", fontWeight = FontWeight.SemiBold)
                                            Text("Notice: ${p.standardNoticeValue} ${p.standardNoticeUnit} | Mode: ${p.approvalMode}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Switch(checked = p.enabled, onCheckedChange = { onTogglePolicy(p.id, it) })
                                    }
                                }
                            }
                        }
                        val filtered = state.applications.filter {
                            state.searchQuery.isBlank() ||
                                it.employeeName.contains(state.searchQuery, true) ||
                                it.applicationNumber.contains(state.searchQuery, true)
                        }
                        if (filtered.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_applications)) }
                        } else {
                            items(filtered, key = { it.id }) { app ->
                                Card(modifier = Modifier.fillMaxWidth().testTag("ex_admin_app_${app.id}")) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${app.applicationNumber} • ${app.employeeName} (${app.employeeCode})", fontWeight = FontWeight.Bold)
                                        Text("Status: ${app.status} | Resig: ${app.resignationDateIso} | Proposed LWD: ${app.proposedLastWorkingDateIso}")
                                        Text("Reason: ${app.reasonCategory} — ${app.reasonDetail}")
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (canReview && app.status in setOf("SUBMITTED", "PENDING_HR_REVIEW")) {
                                                Button(onClick = { onHrReview(app.id, true, "HR verified") }) { Text("HR Verify") }
                                                OutlinedButton(onClick = { decisionApp = app to false }) { Text(stringResource(R.string.ex_btn_reject)) }
                                            }
                                            if (canApprove && app.status in setOf("PENDING_ADMIN_APPROVAL", "SUBMITTED", "PENDING_HR_REVIEW")) {
                                                Button(onClick = { decisionApp = app to true }) { Text(stringResource(R.string.ex_btn_approve)) }
                                                OutlinedButton(onClick = { decisionApp = app to false }) { Text(stringResource(R.string.ex_btn_reject)) }
                                            }
                                            if (canApprove && app.status == "WITHDRAWAL_REQUESTED") {
                                                Button(onClick = { onDecideWithdrawal(app.id, true, "Withdrawal approved") }) { Text("Approve Withdrawal") }
                                                OutlinedButton(onClick = { onDecideWithdrawal(app.id, false, "Withdrawal declined") }) { Text("Decline") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (state.exits.isNotEmpty()) {
                            item { Text("Employee Exit Records", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                            items(state.exits, key = { "exit_${it.id}" }) { ex ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${ex.exitNumber} • ${ex.employeeName} (${ex.exitStatus})", fontWeight = FontWeight.Bold)
                                        Text("Expected LWD: ${ex.expectedLastWorkingDateIso} | Actual: ${ex.actualLastWorkingDateIso.ifBlank { "-" }} | Settlement: ${ex.finalSettlementStatus}")
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (canApprove && ex.exitStatus != "COMPLETED") {
                                                Button(onClick = { completeTargetExit = ex }) { Text(stringResource(R.string.ex_btn_complete_exit)) }
                                            }
                                            if (canApprove && ex.exitStatus == "COMPLETED" && !ex.reinstated) {
                                                OutlinedButton(onClick = { reinstateTargetExitId = ex.id }) { Text(stringResource(R.string.ex_btn_reinstate)) }
                                            }
                                            if (canManageDocuments) {
                                                OutlinedButton(onClick = { onGenerateDoc(ex, ExitDocumentType.RESIGNATION_APPROVAL_LETTER) }) { Text("Approval Letter") }
                                                if (ex.exitStatus == "COMPLETED") {
                                                    OutlinedButton(onClick = { onGenerateDoc(ex, ExitDocumentType.RELIEVING_LETTER) }) { Text("Relieving Letter") }
                                                    OutlinedButton(onClick = { onGenerateDoc(ex, ExitDocumentType.EXPERIENCE_CERTIFICATE) }) { Text("Experience Cert") }
                                                    OutlinedButton(onClick = { onGenerateDoc(ex, ExitDocumentType.NO_DUES_CERTIFICATE) }) { Text("No-Dues Cert") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (state.noticePeriods.isEmpty()) {
                            item { Text("No notice period records yet.") }
                        } else {
                            items(state.noticePeriods, key = { it.id }) { n ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${n.employeeName} • ${n.status}", fontWeight = FontWeight.Bold)
                                        Text("Start: ${n.startDateIso} | Required: ${n.requiredDays}d | Served: ${n.servedDays}d | Rem: ${n.remainingDays}d")
                                        Text("Buyout: INR ${n.buyoutAmount} (Approved: ${n.buyoutApproved})")
                                        if (canManageNotice) {
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(onClick = {
                                                    onUpdateNotice(n, NoticePeriodStatus.EARLY_RELEASE_APPROVED, n.remainingDays, n.extendedDays, todayIso, true, false, "Authorized early release")
                                                }) { Text("Early Release") }
                                                OutlinedButton(onClick = {
                                                    onUpdateNotice(n, NoticePeriodStatus.BUYOUT_APPROVED, n.waivedDays, n.extendedDays, n.confirmedLastWorkingDateIso.ifBlank { n.expectedLastWorkingDateIso }, false, true, "Policy buyout calculation")
                                                }) { Text("Approve Buyout") }
                                                OutlinedButton(onClick = {
                                                    onUpdateNotice(n, NoticePeriodStatus.WAIVED, n.requiredDays, n.extendedDays, n.confirmedLastWorkingDateIso.ifBlank { n.expectedLastWorkingDateIso }, false, false, "Authorized full waiver")
                                                }) { Text("Waive") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (canManageHandover && state.exits.isNotEmpty()) {
                            item {
                                Button(onClick = { addHandoverExit = state.exits.first() }) { Text("+ Add Handover Task") }
                            }
                        }
                        if (state.handovers.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_handovers)) }
                        } else {
                            items(state.handovers, key = { it.id }) { t ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${t.employeeName}: ${t.title} (${t.status})", fontWeight = FontWeight.Bold)
                                        Text("Due: ${t.dueDateIso} | Mandatory: ${t.mandatory} | Note: ${t.employeeSubmissionNote.ifBlank { "-" }}")
                                        if (canManageHandover && !t.parsedStatus().isDone) {
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { onReviewHandover(t.id, HandoverTaskStatus.APPROVED, "Verified handover") }) { Text(stringResource(R.string.ex_btn_approve)) }
                                                OutlinedButton(onClick = { onReviewHandover(t.id, HandoverTaskStatus.REJECTED, "Incomplete handover details") }) { Text("Reopen/Reject") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        if (canManageAssets && state.exits.isNotEmpty()) {
                            item {
                                Button(onClick = { addAssetExit = state.exits.first() }) { Text("+ Track Asset Return") }
                            }
                        }
                        if (state.assets.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_assets)) }
                        } else {
                            items(state.assets, key = { it.id }) { a ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${a.employeeName}: ${a.assetName} (${a.status})", fontWeight = FontWeight.Bold)
                                        Text("Category: ${a.assetCategory} | Tag: ${a.serialOrTagNumber.ifBlank { "-" }}")
                                        if (canManageAssets && !a.parsedStatus().isResolved) {
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { onVerifyAsset(a.id, AssetReturnStatus.RETURNED, "Good", "", "0.00") }) { Text("Mark Returned") }
                                                OutlinedButton(onClick = { onVerifyAsset(a.id, AssetReturnStatus.DAMAGED, "Damaged", "Inspection noted damage", "0.00") }) { Text("Damaged") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        if (!canManageInterview) {
                            item { Text("Confidential exit interviews require exitInterviewMgmt permission.") }
                        } else if (state.interviews.isEmpty()) {
                            item { Text("No confidential exit interviews submitted yet.") }
                        } else {
                            items(state.interviews, key = { it.id }) { iv ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${iv.employeeName} (CONFIDENTIAL)", fontWeight = FontWeight.Bold)
                                        Text("Submitted: ${iv.submittedAtIso} | Primary Reason: ${iv.primaryReason}")
                                        Text("Would Recommend: ${iv.wouldRecommend}")
                                        if (iv.confidentialComments.isNotBlank()) Text("Comments: ${iv.confidentialComments}")
                                    }
                                }
                            }
                        }
                    }

                    5 -> {
                        if (canManageClearance && state.exits.isNotEmpty()) {
                            item {
                                Button(onClick = { addClearanceExit = state.exits.first() }) { Text("+ Add Clearance Dept") }
                            }
                        }
                        if (state.clearances.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_clearances)) }
                        } else {
                            items(state.clearances, key = { it.id }) { c ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${c.employeeName} • ${c.departmentName} (${c.status})", fontWeight = FontWeight.Bold)
                                        Text("${c.checklistDescription} | Mandatory: ${c.mandatory}")
                                        if (canManageClearance && !c.parsedStatus().isSatisfied) {
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { onUpdateClearance(c.id, ClearanceStatus.CLEARED, "Cleared", "0.00") }) { Text("Clear") }
                                                OutlinedButton(onClick = { onUpdateClearance(c.id, ClearanceStatus.REJECTED, "Pending dues found", "0.00") }) { Text(stringResource(R.string.ex_btn_reject)) }
                                                OutlinedButton(onClick = { onUpdateClearance(c.id, ClearanceStatus.WAIVED, "Authorized waiver", "0.00") }) { Text("Waive") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    6 -> {
                        if (canManageSettlement && state.exits.isNotEmpty()) {
                            item {
                                Button(onClick = { settlementExit = state.exits.first() }) { Text("+ Calculate F&F Draft") }
                            }
                        }
                        if (state.settlements.isEmpty()) {
                            item { Text(stringResource(R.string.ex_no_settlements)) }
                        } else {
                            items(state.settlements, key = { it.id }) { st ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${st.settlementNumber} • ${st.employeeName} (${st.status})", fontWeight = FontWeight.Bold)
                                        Text("Earnings: ${st.totalEarnings} | Deductions: ${st.totalDeductions} | Net: ${st.currency} ${st.netPayable}")
                                        Text("Loan Rec: ${st.loanRecoveryAmount} | Adv Rec: ${st.advanceRecoveryAmount} | Buyout: ${st.noticeBuyoutAmount}")
                                        Text("Bank Transfer: ${st.bankTransferStatus}", style = MaterialTheme.typography.labelSmall)
                                        if (canManageSettlement) {
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (st.status == "DRAFT") {
                                                    Button(onClick = { onTransitionSettlement(st.id, FinalSettlementStatus.PENDING_ADMIN_APPROVAL, "HR reviewed", "", "") }) { Text("Send for Admin Approval") }
                                                }
                                                if (st.status == "PENDING_ADMIN_APPROVAL") {
                                                    Button(onClick = { onTransitionSettlement(st.id, FinalSettlementStatus.APPROVED, "Approved", "", "") }) { Text("Approve") }
                                                }
                                                if (st.status == "APPROVED") {
                                                    Button(onClick = { onTransitionSettlement(st.id, FinalSettlementStatus.FINALIZED, "Locked snapshot", "", "") }) { Text("Finalize & Lock") }
                                                }
                                                if (canManageDocuments && st.parsedStatus().isImmutableSnapshot) {
                                                    val ex = state.exits.firstOrNull { it.id == st.exitId }
                                                    if (ex != null) {
                                                        OutlinedButton(onClick = { onGenerateDoc(ex, ExitDocumentType.FULL_FINAL_SETTLEMENT_STATEMENT) }) { Text("F&F Statement PDF") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    7 -> {
                        if (!canViewReports) {
                            item { Text("Reports require exitReportView permission.") }
                        } else {
                            item {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ExitReportType.entries.forEach { rt ->
                                        FilterChip(
                                            selected = state.selectedReport?.type == rt,
                                            onClick = { onGenerateReport(rt) },
                                            label = { Text(rt.label) },
                                        )
                                    }
                                }
                            }
                            state.selectedReport?.let { rep ->
                                item {
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(rep.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text("Rows: ${rep.rows.size} | ${rep.summaryTotals.joinToString { "${it.first}: ${it.second}" }}")
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { onExportCsv(rep) }) { Text(stringResource(R.string.ex_btn_export_csv)) }
                                                OutlinedButton(onClick = { onExportPdf(rep) }) { Text(stringResource(R.string.ex_btn_export_pdf)) }
                                            }
                                        }
                                    }
                                }
                                items(rep.rows.take(50)) { row ->
                                    Text(row.cols.joinToString(" | "), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    8 -> {
                        if (state.auditEntries.isEmpty()) {
                            item { Text("No exit audit history yet.") }
                        } else {
                            items(state.auditEntries, key = { it.id }) { a ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text("${a.eventType} • ${a.createdAtIso}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                        Text(a.summary, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPolicyDialog) {
        var code by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var noticeDays by remember { mutableStateOf("30") }
        var buyoutAllowed by remember { mutableStateOf(false) }
        var buyoutDivisor by remember { mutableStateOf("30") }
        var withdrawalAllowed by remember { mutableStateOf(true) }
        var handoverMand by remember { mutableStateOf(true) }
        var assetMand by remember { mutableStateOf(true) }
        var interviewMand by remember { mutableStateOf(false) }
        var clearanceMand by remember { mutableStateOf(true) }
        var clearanceDepts by remember { mutableStateOf("HR,IT,Finance,Admin") }
        AlertDialog(
            onDismissRequest = { showPolicyDialog = false },
            title = { Text("Create Resignation Policy") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { OutlinedTextField(code, { code = it }, label = { Text("Policy Code") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(name, { name = it }, label = { Text("Policy Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(noticeDays, { noticeDays = it }, label = { Text("Standard Notice Value (Days)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    item { OutlinedTextField(clearanceDepts, { clearanceDepts = it }, label = { Text("Default Clearance Depts (comma-sep)") }, modifier = Modifier.fillMaxWidth()) }
                    item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(buyoutAllowed, { buyoutAllowed = it }); Text("Allow Notice Buyout") } }
                    if (buyoutAllowed) {
                        item { OutlinedTextField(buyoutDivisor, { buyoutDivisor = it }, label = { Text("Buyout Daily Divisor") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                    }
                    item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(withdrawalAllowed, { withdrawalAllowed = it }); Text("Allow Withdrawal") } }
                    item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(handoverMand, { handoverMand = it }); Text("Handover Mandatory") } }
                    item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(assetMand, { assetMand = it }); Text("Asset Return Mandatory") } }
                    item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(interviewMand, { interviewMand = it }); Text("Exit Interview Mandatory") } }
                    item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(clearanceMand, { clearanceMand = it }); Text("No-Dues Mandatory") } }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSavePolicy(
                        ExitPolicyFormInput(
                            policyCode = code,
                            name = name,
                            enabled = true,
                            status = ExitPolicyStatus.ACTIVE,
                            standardNoticeValue = noticeDays.toIntOrNull() ?: 0,
                            standardNoticeUnit = NoticePeriodUnit.DAYS,
                            noticeDayCalcMode = NoticeDayCalculationMode.CALENDAR_DAYS,
                            noticeBuyoutAllowed = buyoutAllowed,
                            buyoutDailyDivisor = if (buyoutAllowed) buyoutDivisor else "0",
                            withdrawalAllowed = withdrawalAllowed,
                            approvalMode = ExitApprovalMode.HR_THEN_ADMIN,
                            handoverMandatory = handoverMand,
                            assetReturnMandatory = assetMand,
                            exitInterviewMandatory = interviewMand,
                            noDuesClearanceMandatory = clearanceMand,
                            defaultClearanceDepartments = clearanceDepts.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                            loanRecoveryRule = ExitLoanRecoveryRule.MANUAL_SELECTION,
                        ),
                    )
                    showPolicyDialog = false
                }) { Text("Save Policy") }
            },
            dismissButton = { TextButton(onClick = { showPolicyDialog = false }) { Text("Cancel") } },
        )
    }

    if (showInterviewCfgDialog) {
        var enabled by remember { mutableStateOf(state.interviewConfig?.enabled ?: true) }
        var mandatory by remember { mutableStateOf(state.interviewConfig?.mandatory ?: false) }
        var questionsText by remember { mutableStateOf(state.interviewConfig?.questions?.joinToString("\n").orEmpty()) }
        AlertDialog(
            onDismissRequest = { showInterviewCfgDialog = false },
            title = { Text("Configure Exit Interview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(enabled, { enabled = it }); Text("Enable Exit Interview") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(mandatory, { mandatory = it }); Text("Mandatory Before Exit Completion") }
                    OutlinedTextField(questionsText, { questionsText = it }, label = { Text("Questions (one per line)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveInterviewConfig(enabled, mandatory, questionsText.lines())
                    showInterviewCfgDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showInterviewCfgDialog = false }) { Text("Cancel") } },
        )
    }

    decisionApp?.let { (app, isApprove) ->
        var remarks by remember { mutableStateOf("") }
        var lwd by remember { mutableStateOf(app.proposedLastWorkingDateIso) }
        AlertDialog(
            onDismissRequest = { decisionApp = null },
            title = { Text(if (isApprove) "Approve Resignation" else "Reject Resignation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isApprove) {
                        OutlinedTextField(lwd, { lwd = it }, label = { Text("Confirmed LWD (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(remarks, { remarks = it }, label = { Text(if (isApprove) "Approval Remarks" else "Mandatory Rejection Remarks") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onAdminDecide(app, isApprove, remarks, lwd); decisionApp = null }) {
                    Text(if (isApprove) "Approve" else "Reject")
                }
            },
            dismissButton = { TextButton(onClick = { decisionApp = null }) { Text("Cancel") } },
        )
    }

    settlementExit?.let { ex ->
        var pendingSal by remember { mutableStateOf("0.00") }
        var otAmt by remember { mutableStateOf("0.00") }
        var leaveDays by remember { mutableStateOf("0.00") }
        var leaveRate by remember { mutableStateOf("0.00") }
        var loanRec by remember { mutableStateOf("0.00") }
        var remarks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { settlementExit = null },
            title = { Text("Calculate F&F Draft (${ex.employeeName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(pendingSal, { pendingSal = it }, label = { Text("Pending Salary (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(otAmt, { otAmt = it }, label = { Text("Approved OT Amount (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(leaveDays, { leaveDays = it }, label = { Text("Eligible Leave Encash Days") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(leaveRate, { leaveRate = it }, label = { Text("Leave Encash Daily Rate (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(loanRec, { loanRec = it }, label = { Text("Approved Manual Loan Recovery (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(remarks, { remarks = it }, label = { Text("Remarks") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveSettlementDraft(ex, pendingSal, otAmt, leaveDays, leaveRate, loanRec, remarks)
                    settlementExit = null
                }) { Text("Save Draft") }
            },
            dismissButton = { TextButton(onClick = { settlementExit = null }) { Text("Cancel") } },
        )
    }

    completeTargetExit?.let { ex ->
        var actualLwd by remember { mutableStateOf(ex.expectedLastWorkingDateIso.ifBlank { todayIso }) }
        AlertDialog(
            onDismissRequest = { completeTargetExit = null },
            title = { Text("Complete Exit — ${ex.employeeName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This will mark employee status as EXITED and inactive ONLY if all mandatory handover, asset, interview, and no-dues clearances are complete. Firebase Auth identity and records are preserved.")
                    OutlinedTextField(actualLwd, { actualLwd = it }, label = { Text("Actual LWD (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onCompleteExit(ex, actualLwd); completeTargetExit = null }) { Text("Complete Exit") }
            },
            dismissButton = { TextButton(onClick = { completeTargetExit = null }) { Text("Cancel") } },
        )
    }

    reinstateTargetExitId?.let { exId ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reinstateTargetExitId = null },
            title = { Text("Reinstate Employee") },
            text = { OutlinedTextField(reason, { reason = it }, label = { Text("Mandatory Reinstatement Reason") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { onReinstate(exId, reason); reinstateTargetExitId = null }) { Text("Reinstate") } },
            dismissButton = { TextButton(onClick = { reinstateTargetExitId = null }) { Text("Cancel") } },
        )
    }

    addHandoverExit?.let { ex ->
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var resp by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addHandoverExit = null },
            title = { Text("Add Handover Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Task Title") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(resp, { resp = it }, label = { Text("Responsible Person") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onAddHandover(ex, title, desc, resp, ex.expectedLastWorkingDateIso, true); addHandoverExit = null }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { addHandoverExit = null }) { Text("Cancel") } },
        )
    }

    addAssetExit?.let { ex ->
        var cat by remember { mutableStateOf("IT Equipment") }
        var name by remember { mutableStateOf("") }
        var serial by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addAssetExit = null },
            title = { Text("Track Company Asset") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(cat, { cat = it }, label = { Text("Category") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(name, { name = it }, label = { Text("Asset Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(serial, { serial = it }, label = { Text("Serial / Tag #") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onAddAsset(ex, cat, name, serial, ex.expectedLastWorkingDateIso, true); addAssetExit = null }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { addAssetExit = null }) { Text("Cancel") } },
        )
    }

    addClearanceExit?.let { ex ->
        var dept by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addClearanceExit = null },
            title = { Text("Add No-Dues Clearance Department") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(dept, { dept = it }, label = { Text("Department Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(desc, { desc = it }, label = { Text("Checklist Description") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onAddClearance(ex, dept, desc, true); addClearanceExit = null }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { addClearanceExit = null }) { Text("Cancel") } },
        )
    }
}
