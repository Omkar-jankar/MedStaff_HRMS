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
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.LoanApplicationFormInput
import com.example.models.LoanConstants
import com.example.models.LoanEmployeeTab
import com.example.models.LoanTransactionType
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

@Composable
fun EmployeeLoanScreen(
    state: LoanUiState,
    onSelectTab: (LoanEmployeeTab) -> Unit,
    onUpdateApplicationForm: (LoanApplicationFormInput) -> Unit,
    onSubmitApplication: (Boolean) -> Unit,
    onWithdrawApplication: (String) -> Unit,
    onOpenLoanDetail: (String) -> Unit,
    onCloseLoanDetail: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackClicked() }
    val f = state.applicationForm
    val activePolicies = state.policies.filter { it.active && it.enabled && it.transactionType == f.transactionType.name }
    val selectedAccount = state.accounts.firstOrNull { it.id == state.selectedLoanId }

    Box(
        modifier = modifier.fillMaxSize().testTag("loan_employee_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.fillMaxSize().widthIn(max = 640.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.testTag("loan_emp_back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ln_emp_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Backend: ${LoanConstants.BACKEND_STATUS} | Auto-Transfer: ${LoanConstants.AUTO_BANK_TRANSFER_STATUS}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                }
            }
            if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MedicalTeal)

            PrimaryScrollableTabRow(selectedTabIndex = state.employeeTab.ordinal, edgePadding = 12.dp) {
                LoanEmployeeTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("loan_emp_tab_${tab.name.lowercase()}"),
                        text = { Text(tab.label, maxLines = 1) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (state.employeeTab) {
                    LoanEmployeeTab.APPLY -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Transaction Type", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        LoanTransactionType.entries.forEach { t ->
                                            FilterChip(
                                                selected = f.transactionType == t,
                                                onClick = { onUpdateApplicationForm(f.copy(transactionType = t, policyId = "")) },
                                                label = { Text(t.label) },
                                                modifier = Modifier.testTag("loan_type_chip_${t.name.lowercase()}"),
                                            )
                                        }
                                    }
                                    if (activePolicies.isEmpty()) {
                                        Text(stringResource(R.string.ln_no_active_policy), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                                    } else {
                                        activePolicies.forEach { p ->
                                            FilterChip(
                                                selected = f.policyId == p.id || (f.policyId.isBlank() && activePolicies.first().id == p.id),
                                                onClick = { onUpdateApplicationForm(f.copy(policyId = p.id)) },
                                                label = { Text("${p.policyName} (v${p.version})") },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            state.previewEligibility?.let { elig ->
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Eligibility Check", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                            LoanStatusPill(if (elig.eligible) "ELIGIBLE" else "INELIGIBLE")
                                        }
                                        LoanMetricRow("Eligible Max Amount", SalarySlipFormatter.formatInrIndian(elig.eligibleMaxAmount))
                                        LoanMetricRow("Existing Outstanding (${f.transactionType.label})", SalarySlipFormatter.formatInrIndian(elig.existingOutstanding))
                                        LoanMetricRow("Existing Monthly Recovery", SalarySlipFormatter.formatInrIndian(elig.existingMonthlyRecovery))
                                        elig.reasons.forEach { r ->
                                            Text("• $r", style = MaterialTheme.typography.labelSmall, color = StatusErrorFg)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = f.purpose,
                                        onValueChange = { onUpdateApplicationForm(f.copy(purpose = it)) },
                                        label = { Text("Purpose") },
                                        modifier = Modifier.fillMaxWidth().testTag("loan_emp_purpose_input"),
                                    )
                                    OutlinedTextField(
                                        value = f.requestedAmountText,
                                        onValueChange = { onUpdateApplicationForm(f.copy(requestedAmountText = it)) },
                                        label = { Text("Requested Amount (INR)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.fillMaxWidth().testTag("loan_emp_amount_input"),
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = f.preferredInstallmentsText,
                                            onValueChange = { onUpdateApplicationForm(f.copy(preferredInstallmentsText = it)) },
                                            label = { Text("Installments") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedTextField(
                                            value = f.preferredFirstRecoveryMonth,
                                            onValueChange = { onUpdateApplicationForm(f.copy(preferredFirstRecoveryMonth = it)) },
                                            label = { Text("First Month (YYYY-MM)") },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    OutlinedTextField(
                                        value = f.supportingDocTitle,
                                        onValueChange = { onUpdateApplicationForm(f.copy(supportingDocTitle = it)) },
                                        label = { Text("Supporting Doc Title (Metadata Only)") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        value = f.remarks,
                                        onValueChange = { onUpdateApplicationForm(f.copy(remarks = it)) },
                                        label = { Text("Additional Remarks") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    state.previewCalc?.let { calc ->
                                        HorizontalDivider()
                                        Text("Estimated Repayment (BigDecimal)", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                                        LoanMetricRow("Estimated Installment / Mo", SalarySlipFormatter.formatInrIndian(calc.installmentAmount), bold = true)
                                        LoanMetricRow("Total Interest", SalarySlipFormatter.formatInrIndian(calc.interestAmount))
                                        LoanMetricRow("Processing Fee", SalarySlipFormatter.formatInrIndian(calc.processingFee))
                                        LoanMetricRow("Total Payable", SalarySlipFormatter.formatInrIndian(calc.totalPayable))
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { onSubmitApplication(true) },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("loan_emp_save_draft_button"),
                                        ) { Text("Save Draft") }
                                        Button(
                                            onClick = { onSubmitApplication(false) },
                                            enabled = activePolicies.isNotEmpty(),
                                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                            modifier = Modifier.weight(1f).height(48.dp).testTag("loan_emp_submit_button"),
                                        ) {
                                            Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                                            Text("  Submit")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LoanEmployeeTab.APPLICATIONS -> {
                        if (state.applications.isEmpty()) {
                            item { Text(stringResource(R.string.ln_no_applications), style = MaterialTheme.typography.bodySmall) }
                        }
                        items(state.applications, key = { it.id }) { app ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${app.parsedType().label} • ${app.policyName}", fontWeight = FontWeight.Bold)
                                        LoanStatusPill(app.status)
                                    }
                                    LoanMetricRow("Requested Amount", SalarySlipFormatter.formatInrIndian(app.requestedAmount))
                                    LoanMetricRow("Installments / Est. EMI", "${app.preferredInstallments} × ${SalarySlipFormatter.formatInrIndian(app.estimatedInstallment)}")
                                    app.rejectionReason?.let { Text("Rejection: $it", style = MaterialTheme.typography.bodySmall, color = StatusErrorFg) }
                                    if (app.parsedStatus().isOpen) {
                                        TextButton(
                                            onClick = { onWithdrawApplication(app.id) },
                                            modifier = Modifier.align(Alignment.End).height(48.dp),
                                        ) { Text("Withdraw") }
                                    }
                                }
                            }
                        }
                    }

                    LoanEmployeeTab.ACCOUNTS -> {
                        if (state.accounts.isEmpty()) {
                            item { Text(stringResource(R.string.ln_no_accounts), style = MaterialTheme.typography.bodySmall) }
                        }
                        items(state.accounts, key = { it.id }) { acc ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${acc.loanNumber} (${acc.parsedType().label})", fontWeight = FontWeight.Bold)
                                        LoanStatusPill(acc.closureStatus)
                                    }
                                    LoanMetricRow("Original Principal", SalarySlipFormatter.formatInrIndian(acc.originalPrincipal))
                                    LoanMetricRow("Disbursed (${acc.disbursementStatus})", SalarySlipFormatter.formatInrIndian(acc.disbursedAmount))
                                    LoanMetricRow("Total Outstanding", SalarySlipFormatter.formatInrIndian(acc.totalOutstanding), bold = true)
                                    acc.nextDueDateIso?.let { LoanMetricRow("Next Due Date", it) }
                                    OutlinedButton(
                                        onClick = { onOpenLoanDetail(acc.id) },
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                    ) {
                                        Icon(Icons.Outlined.AccountBalance, contentDescription = null)
                                        Text("  View Schedule & Ledger")
                                    }
                                }
                            }
                        }
                    }

                    LoanEmployeeTab.REPAYMENTS -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Separate Loan vs Advance Summary", fontWeight = FontWeight.Bold)
                                    LoanMetricRow("Active Loans Outstanding", SalarySlipFormatter.formatInrIndian(state.accounting.loanTotalOutstanding))
                                    LoanMetricRow("Active Advances Outstanding", SalarySlipFormatter.formatInrIndian(state.accounting.advanceTotalOutstanding))
                                    Text("Select an account in 'My Loans' to inspect installment-level payroll and manual repayments.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedAccount != null) {
        AlertDialog(
            onDismissRequest = onCloseLoanDetail,
            title = { Text("${selectedAccount.loanNumber} Ledger") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(320.dp)) {
                    item {
                        Text("Repayment Schedule (${state.selectedInstallments.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                    items(state.selectedInstallments, key = { it.id }) { inst ->
                        Text("#${inst.installmentNumber} ${inst.dueDateIso}: ${SalarySlipFormatter.formatInrIndian(inst.totalInstallmentAmount)} • Rem ${SalarySlipFormatter.formatInrIndian(inst.remainingAmount)} [${inst.status}]", style = MaterialTheme.typography.bodySmall)
                    }
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text("Ledger Entries (${state.selectedLedger.size})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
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
internal fun LoanStatusPill(raw: String) {
    val bg = when (raw) {
        "APPROVED", "FULLY_DISBURSED", "PAID", "CLOSED", "EARLY_CLOSED", "ELIGIBLE" -> StatusVerifiedBg
        "REJECTED", "CANCELLED", "WITHDRAWN", "EXPIRED", "OVERDUE", "INELIGIBLE" -> StatusErrorBg
        else -> StatusWarningBg
    }
    val fg = when (raw) {
        "APPROVED", "FULLY_DISBURSED", "PAID", "CLOSED", "EARLY_CLOSED", "ELIGIBLE" -> StatusVerifiedFg
        "REJECTED", "CANCELLED", "WITHDRAWN", "EXPIRED", "OVERDUE", "INELIGIBLE" -> StatusErrorFg
        else -> StatusWarningFg
    }
    StatusPillCustom(label = raw, containerColor = bg, contentColor = fg)
}

@Composable
internal fun LoanMetricRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
    }
}
