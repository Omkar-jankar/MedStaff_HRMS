package com.example.presentation.loans

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.LoanAccount
import com.example.models.LoanAdminTab
import com.example.models.LoanApplication
import com.example.models.LoanApplicationStatus
import com.example.models.LoanApprovalMode
import com.example.models.LoanConstants
import com.example.models.LoanInterestMethod
import com.example.models.LoanPaymentMethod
import com.example.models.LoanPolicy
import com.example.models.LoanPolicyFormInput
import com.example.models.LoanTransactionType
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusWarningFg
import java.time.LocalDate

@Composable
fun AdminLoanScreen(
    state: LoanUiState,
    onSelectTab: (LoanAdminTab) -> Unit,
    onUpdateTypeFilter: (LoanTransactionType?) -> Unit,
    onUpdatePolicyForm: (LoanPolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
    onTogglePolicy: (LoanPolicy) -> Unit,
    onHrVerify: (String, String) -> Unit,
    onApprove: (LoanApplication, String) -> Unit,
    onReject: (String, String) -> Unit,
    onOpenLoanDetail: (String) -> Unit,
    onCloseLoanDetail: () -> Unit,
    onRecordDisbursement: (String, String, String, LoanPaymentMethod, String, String) -> Unit,
    onRecordRepayment: (String, String, String, LoanPaymentMethod, String, String, Boolean) -> Unit,
    onPostPayrollRecoveries: (PayrollRun) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackClicked() }
    var rejectTargetId by remember { mutableStateOf<String?>(null) }
    var rejectReason by remember { mutableStateOf("") }
    var disburseTarget by remember { mutableStateOf<LoanAccount?>(null) }
    var repayTarget by remember { mutableStateOf<LoanAccount?>(null) }
    var payAmt by remember { mutableStateOf("") }
    var payRef by remember { mutableStateOf("") }
    var payRemarks by remember { mutableStateOf("") }
    var payMethod by remember { mutableStateOf(LoanPaymentMethod.BANK_TRANSFER) }
    var isEarlyPay by remember { mutableStateOf(false) }

    val selectedAccount = state.accounts.firstOrNull { it.id == state.selectedLoanId }
    val filteredApps = state.applications.filter { state.typeFilter == null || it.transactionType == state.typeFilter.name }
    val filteredAccounts = state.accounts.filter { state.typeFilter == null || it.transactionType == state.typeFilter.name }

    Box(
        modifier = modifier.fillMaxSize().testTag("loan_admin_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.fillMaxSize().widthIn(max = 720.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.testTag("loan_admin_back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ln_admin_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Separate LOAN & SALARY_ADVANCE | Auto-Transfer: ${LoanConstants.AUTO_BANK_TRANSFER_STATUS}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                }
            }
            if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MedicalTeal)

            PrimaryScrollableTabRow(selectedTabIndex = state.adminTab.ordinal, edgePadding = 12.dp) {
                LoanAdminTab.entries.forEach { tab ->
                    Tab(
                        selected = state.adminTab == tab,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("loan_admin_tab_${tab.name.lowercase()}"),
                        text = { Text(tab.label, maxLines = 1) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (state.adminTab) {
                    LoanAdminTab.DASHBOARD -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Employee Loan Accounting (LOAN)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    LoanMetricRow("Active Loans", state.accounting.activeLoansCount.toString())
                                    LoanMetricRow("Total Principal", SalarySlipFormatter.formatInrIndian(state.accounting.loanTotalPrincipal))
                                    LoanMetricRow("Total Outstanding", SalarySlipFormatter.formatInrIndian(state.accounting.loanTotalOutstanding), bold = true)
                                }
                            }
                        }
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Salary Advance Accounting (SALARY_ADVANCE)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    LoanMetricRow("Active Advances", state.accounting.activeAdvancesCount.toString())
                                    LoanMetricRow("Total Principal", SalarySlipFormatter.formatInrIndian(state.accounting.advanceTotalPrincipal))
                                    LoanMetricRow("Total Outstanding", SalarySlipFormatter.formatInrIndian(state.accounting.advanceTotalOutstanding), bold = true)
                                }
                            }
                        }
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Operational Queues", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    LoanMetricRow("Open Applications", state.accounting.pendingApplicationsCount.toString())
                                    LoanMetricRow("Awaiting Disbursement", state.accounting.undisbursedCount.toString())
                                    LoanMetricRow("Calculation Engine", LoanConstants.CALCULATION_VERSION)
                                }
                            }
                        }
                    }

                    LoanAdminTab.POLICIES -> {
                        if (state.access.isAdmin || state.access.canManagePolicies) {
                            item {
                                val pf = state.policyForm
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Configure Policy (No Hardcoded Limits)", fontWeight = FontWeight.Bold)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            LoanTransactionType.entries.forEach { t ->
                                                FilterChip(
                                                    selected = pf.transactionType == t,
                                                    onClick = { onUpdatePolicyForm(pf.copy(transactionType = t)) },
                                                    label = { Text(t.name) },
                                                )
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(pf.policyCode, { onUpdatePolicyForm(pf.copy(policyCode = it)) }, label = { Text("Code") }, modifier = Modifier.weight(1f).testTag("loan_policy_code_input"))
                                            OutlinedTextField(pf.policyName, { onUpdatePolicyForm(pf.copy(policyName = it)) }, label = { Text("Policy Name") }, modifier = Modifier.weight(1.4f).testTag("loan_policy_name_input"))
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(pf.maxLoanAmountText, { onUpdatePolicyForm(pf.copy(maxLoanAmountText = it)) }, label = { Text("Max Amount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                            OutlinedTextField(pf.maxRatioText, { onUpdatePolicyForm(pf.copy(maxRatioText = it)) }, label = { Text("Max Ratio") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(pf.minInstallmentsText, { onUpdatePolicyForm(pf.copy(minInstallmentsText = it)) }, label = { Text("Min Inst.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                            OutlinedTextField(pf.maxInstallmentsText, { onUpdatePolicyForm(pf.copy(maxInstallmentsText = it)) }, label = { Text("Max Inst.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                            OutlinedTextField(pf.minEmploymentMonthsText, { onUpdatePolicyForm(pf.copy(minEmploymentMonthsText = it)) }, label = { Text("Min Mos.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LoanInterestMethod.entries.forEach { m ->
                                                FilterChip(
                                                    selected = pf.interestMethod == m,
                                                    onClick = { onUpdatePolicyForm(pf.copy(interestMethod = m, interestEnabled = m != LoanInterestMethod.NO_INTEREST)) },
                                                    label = { Text(m.name.replace("_", " ")) },
                                                )
                                            }
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(pf.annualInterestRateText, { onUpdatePolicyForm(pf.copy(annualInterestRateText = it)) }, label = { Text("Annual Rate %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                            OutlinedTextField(pf.processingFeeText, { onUpdatePolicyForm(pf.copy(processingFeeText = it)) }, label = { Text("Proc. Fee") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                            OutlinedTextField(pf.maxMonthlyRecoveryText, { onUpdatePolicyForm(pf.copy(maxMonthlyRecoveryText = it)) }, label = { Text("Max Mo. Rec.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LoanApprovalMode.entries.forEach { mode ->
                                                FilterChip(
                                                    selected = pf.approvalMode == mode,
                                                    onClick = { onUpdatePolicyForm(pf.copy(approvalMode = mode)) },
                                                    label = { Text(mode.name) },
                                                )
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = pf.allowPartialDisbursement, onCheckedChange = { onUpdatePolicyForm(pf.copy(allowPartialDisbursement = it)) })
                                            Text("Partial Disbursement", style = MaterialTheme.typography.bodySmall)
                                            Checkbox(checked = pf.earlyRepaymentAllowed, onCheckedChange = { onUpdatePolicyForm(pf.copy(earlyRepaymentAllowed = it)) })
                                            Text("Early Repay", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Button(
                                            onClick = onSavePolicy,
                                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("loan_save_policy_button"),
                                        ) { Text("Save Versioned Policy") }
                                    }
                                }
                            }
                        }
                        items(state.policies, key = { it.id }) { p ->
                            FoundationCard {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${p.policyCode} • ${p.policyName} (v${p.version})", fontWeight = FontWeight.Bold)
                                        Text("${p.transactionType} | Max: ${p.maxLoanAmount} | ${p.interestMethod} ${p.annualInterestRate}% | ${p.approvalMode}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (state.access.isAdmin || state.access.canManagePolicies) {
                                        TextButton(onClick = { onTogglePolicy(p) }, modifier = Modifier.height(48.dp)) {
                                            Text(if (p.active) "Disable" else "Enable")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LoanAdminTab.APPLICATIONS -> {
                        item { TypeFilterRow(state.typeFilter, onUpdateTypeFilter) }
                        items(filteredApps, key = { it.id }) { app ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${app.employeeName} (${app.parsedType().name})", fontWeight = FontWeight.Bold)
                                        LoanStatusPill(app.status)
                                    }
                                    LoanMetricRow("Requested / Installments", "${SalarySlipFormatter.formatInrIndian(app.requestedAmount)} / ${app.preferredInstallments} mos")
                                    LoanMetricRow("Policy / Mode", "${app.policyName} v${app.policyVersion} • ${app.approvalModeSnapshot}")
                                    if (app.parsedStatus().isOpen && (state.access.isAdmin || state.access.canApprove)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (app.parsedStatus() == LoanApplicationStatus.PENDING_HR_VERIFICATION || app.parsedStatus() == LoanApplicationStatus.SUBMITTED) {
                                                OutlinedButton(onClick = { onHrVerify(app.id, "Verified") }, modifier = Modifier.weight(1f).height(48.dp)) { Text("HR Verify") }
                                            }
                                            if (app.parsedStatus() == LoanApplicationStatus.PENDING_ADMIN_APPROVAL || app.parsedApprovalMode() != LoanApprovalMode.HR_THEN_ADMIN) {
                                                Button(onClick = { onApprove(app, "Approved") }, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.weight(1f).height(48.dp)) { Text("Approve") }
                                            }
                                            TextButton(onClick = { rejectTargetId = app.id; rejectReason = "" }, modifier = Modifier.height(48.dp)) {
                                                Text("Reject", color = StatusErrorFg)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LoanAdminTab.ACCOUNTS -> {
                        item { TypeFilterRow(state.typeFilter, onUpdateTypeFilter) }
                        items(filteredAccounts, key = { it.id }) { acc ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${acc.loanNumber} • ${acc.employeeName}", fontWeight = FontWeight.Bold)
                                        LoanStatusPill(acc.closureStatus)
                                    }
                                    LoanMetricRow("Type / Disbursed", "${acc.transactionType} • ${SalarySlipFormatter.formatInrIndian(acc.disbursedAmount)} (${acc.disbursementStatus})")
                                    LoanMetricRow("Principal / Outstanding", "${SalarySlipFormatter.formatInrIndian(acc.originalPrincipal)} / ${SalarySlipFormatter.formatInrIndian(acc.totalOutstanding)}", bold = true)
                                    LoanMetricRow("Repaid (Payroll / Manual)", "${SalarySlipFormatter.formatInrIndian(acc.totalRepaidPayroll)} / ${SalarySlipFormatter.formatInrIndian(acc.totalRepaidManual)}")
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { onOpenLoanDetail(acc.id) }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Ledger") }
                                        if (state.access.isAdmin || state.access.canDisburse) {
                                            OutlinedButton(onClick = { disburseTarget = acc; payAmt = ""; payRef = ""; payRemarks = "" }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Disburse") }
                                        }
                                        if (state.access.isAdmin || state.access.canRecordRepayments) {
                                            Button(onClick = { repayTarget = acc; payAmt = ""; payRef = ""; payRemarks = ""; isEarlyPay = false }, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.weight(1f).height(48.dp)) { Text("Repay") }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LoanAdminTab.RECOVERY -> {
                        item {
                            Text("Idempotent Payroll Recovery Posting — only FINALIZED runs are accepted. Pending/draft payroll previews NEVER mark installments PAID.", style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                        }
                        val finalizedRuns = state.payrollRuns.filter {
                            val st = PayrollWorkflowStatus.fromRaw(it.status)
                            st == PayrollWorkflowStatus.FINALIZED || st == PayrollWorkflowStatus.PARTIALLY_PAID || st == PayrollWorkflowStatus.PAID
                        }
                        if (finalizedRuns.isEmpty()) {
                            item { Text("No finalized payroll runs found.", style = MaterialTheme.typography.bodySmall) }
                        }
                        items(finalizedRuns, key = { it.id }) { run ->
                            FoundationCard {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${run.periodCode} (v${run.version})", fontWeight = FontWeight.Bold)
                                        Text("Status: ${run.status}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = { onPostPayrollRecoveries(run) },
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        modifier = Modifier.height(48.dp),
                                    ) { Text("Post Recoveries") }
                                }
                            }
                        }
                    }

                    LoanAdminTab.AUDIT -> {
                        items(state.audit, key = { it.id }) { log ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text("${log.action} • ${log.entityType}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                    Text("${log.summary} — ${log.actorLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (rejectTargetId != null) {
        AlertDialog(
            onDismissRequest = { rejectTargetId = null },
            title = { Text("Reject Application") },
            text = { OutlinedTextField(rejectReason, { rejectReason = it }, label = { Text("Mandatory Rejection Remarks") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = { rejectTargetId?.let { onReject(it, rejectReason) }; rejectTargetId = null }) { Text("Confirm Reject", color = StatusErrorFg) }
            },
            dismissButton = { TextButton(onClick = { rejectTargetId = null }) { Text("Cancel") } },
        )
    }

    disburseTarget?.let { acc ->
        AlertDialog(
            onDismissRequest = { disburseTarget = null },
            title = { Text("Record Disbursement — ${acc.loanNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Manual confirmation only. Automated bank transfer: NOT_CONFIGURED.", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                    OutlinedTextField(payAmt, { payAmt = it }, label = { Text("Disbursed Amount (INR)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(payRef, { payRef = it }, label = { Text("Payment Reference (unique)") })
                    OutlinedTextField(payRemarks, { payRemarks = it }, label = { Text("Remarks") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRecordDisbursement(acc.id, payAmt, LocalDate.now().toString(), payMethod, payRef, payRemarks)
                    disburseTarget = null
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { disburseTarget = null }) { Text("Cancel") } },
        )
    }

    repayTarget?.let { acc ->
        AlertDialog(
            onDismissRequest = { repayTarget = null },
            title = { Text("Record Manual Repayment — ${acc.loanNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Never enter UPI PINs or bank passwords.", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                    OutlinedTextField(payAmt, { payAmt = it }, label = { Text("Amount (INR)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(payRef, { payRef = it }, label = { Text("Transaction Reference") })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LoanPaymentMethod.entries.forEach { m ->
                            FilterChip(selected = payMethod == m, onClick = { payMethod = m }, label = { Text(m.name) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isEarlyPay, onCheckedChange = { isEarlyPay = it })
                        Text("Early Repayment / Closure", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(payRemarks, { payRemarks = it }, label = { Text("Remarks") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRecordRepayment(acc.id, payAmt, LocalDate.now().toString(), payMethod, payRef, payRemarks, isEarlyPay)
                    repayTarget = null
                }) { Text("Record") }
            },
            dismissButton = { TextButton(onClick = { repayTarget = null }) { Text("Cancel") } },
        )
    }

    if (selectedAccount != null) {
        AlertDialog(
            onDismissRequest = onCloseLoanDetail,
            title = { Text("${selectedAccount.loanNumber} Schedule & Ledger") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(340.dp)) {
                    item { Text("Installments (${state.selectedInstallments.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium) }
                    items(state.selectedInstallments, key = { it.id }) { inst ->
                        Text("#${inst.installmentNumber} ${inst.dueDateIso} | P:${inst.principalAmount} I:${inst.interestAmount} | Rem:${inst.remainingAmount} [${inst.status}]", style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Disbursements (${state.selectedDisbursements.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                    items(state.selectedDisbursements, key = { it.id }) { d ->
                        Text("${d.disbursementDateIso}: ${SalarySlipFormatter.formatInrIndian(d.amount)} (${d.paymentMethod} / ${d.paymentReference})", style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Ledger (${state.selectedLedger.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                    items(state.selectedLedger, key = { it.id }) { entry ->
                        Text("${entry.entryDateIso} • ${entry.entryType}: ${SalarySlipFormatter.formatInrIndian(entry.amount)} (Bal ${SalarySlipFormatter.formatInrIndian(entry.balanceAfter)})", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = onCloseLoanDetail) { Text("Close") } },
        )
    }
}

@Composable
private fun TypeFilterRow(selected: LoanTransactionType?, onSelect: (LoanTransactionType?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") })
        FilterChip(selected = selected == LoanTransactionType.LOAN, onClick = { onSelect(LoanTransactionType.LOAN) }, label = { Text("LOAN") })
        FilterChip(selected = selected == LoanTransactionType.SALARY_ADVANCE, onClick = { onSelect(LoanTransactionType.SALARY_ADVANCE) }, label = { Text("SALARY_ADVANCE") })
    }
}
