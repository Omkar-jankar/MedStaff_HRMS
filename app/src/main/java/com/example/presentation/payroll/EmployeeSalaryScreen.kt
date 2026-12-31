package com.example.presentation.payroll

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.PayrollEmployeeTab
import com.example.models.PayrollWorkflowStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun EmployeeSalaryScreen(
    state: PayrollUiState,
    onSelectTab: (PayrollEmployeeTab) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackClicked() }
    val activeStructure = state.myStructures.firstOrNull { it.isActive() }
    val latest = state.myPayrollRecords.firstOrNull()

    Box(
        modifier = modifier.fillMaxSize().testTag("payroll_employee_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 640.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.testTag("payroll_emp_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.pay_emp_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.pay_slip_phase22_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ScrollableTabRow(selectedTabIndex = state.employeeTab.ordinal, edgePadding = 12.dp) {
                PayrollEmployeeTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("payroll_emp_tab_${tab.name.lowercase()}"),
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
                    PayrollEmployeeTab.SUMMARY -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(stringResource(R.string.pay_emp_latest_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    if (latest == null) {
                                        Text(stringResource(R.string.pay_emp_no_records), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Period: ${latest.periodCode}", fontWeight = FontWeight.SemiBold)
                                            StatusPillCustom(
                                                if (latest.onHold) "ON_HOLD" else latest.paymentStatus,
                                                if (latest.onHold) StatusErrorBg else if (latest.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) StatusVerifiedBg else StatusWarningBg,
                                                if (latest.onHold) StatusErrorFg else if (latest.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) StatusVerifiedFg else StatusWarningFg,
                                            )
                                        }
                                        SalaryLine("Gross Earnings", "₹${latest.grossSalary}")
                                        SalaryLine("Total Deductions", "₹${latest.totalDeductions}")
                                        SalaryLine("OT Earnings", "₹${latest.otEarnings}")
                                        SalaryLine("Loan/Advance Recovery", "₹${latest.loanRecoveryAmount}")
                                        HorizontalDivider()
                                        SalaryLine("Net Salary", "₹${latest.netSalary}", bold = true)
                                        Text("Payable: ${latest.payableDays}d | Paid Leave: ${latest.paidLeaveDays}d | Unpaid Leave: ${latest.unpaidLeaveDays}d", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        latest.holdReason?.let { Text("Hold Reason: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                        }
                    }

                    PayrollEmployeeTab.CURRENT_STRUCTURE -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(stringResource(R.string.pay_emp_structure_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    if (activeStructure == null) {
                                        Text(stringResource(R.string.pay_emp_no_structure), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        Text("${activeStructure.structureName} (v${activeStructure.version})", fontWeight = FontWeight.SemiBold)
                                        Text("Effective: ${activeStructure.effectiveFromIso}..${activeStructure.effectiveToIso.ifBlank { "Open" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        HorizontalDivider()
                                        SalaryLine("Basic Salary", "₹${activeStructure.basicSalary}")
                                        activeStructure.earnings.forEach { SalaryLine(it.componentName, "₹${it.estimatedAmount}") }
                                        HorizontalDivider()
                                        activeStructure.deductions.forEach { SalaryLine(it.componentName, "-₹${it.estimatedAmount}") }
                                        HorizontalDivider()
                                        SalaryLine("Estimated Gross", "₹${activeStructure.grossSalary}")
                                        SalaryLine("Estimated Net", "₹${activeStructure.estimatedNetSalary}", bold = true)
                                    }
                                }
                            }
                        }
                    }

                    PayrollEmployeeTab.BREAKDOWN -> {
                        if (latest == null) {
                            item { Text(stringResource(R.string.pay_emp_no_records), style = MaterialTheme.typography.bodySmall) }
                        } else {
                            item { Text("Earnings Breakdown (${latest.periodCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                            items(latest.earningsBreakdown) { line ->
                                FoundationCard {
                                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(Modifier.weight(1f)) {
                                            Text(line.componentName, fontWeight = FontWeight.Medium)
                                            if (line.note.isNotBlank()) Text(line.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text("₹${line.amount}", fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                                    }
                                }
                            }
                            item { Text("Deductions Breakdown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                            items(latest.deductionsBreakdown) { line ->
                                FoundationCard {
                                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(line.componentName, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                        Text("-₹${line.amount}", fontWeight = FontWeight.SemiBold, color = StatusErrorFg)
                                    }
                                }
                            }
                        }
                    }

                    PayrollEmployeeTab.HISTORY -> {
                        if (state.myPayrollRecords.isEmpty()) {
                            item { Text(stringResource(R.string.pay_emp_no_records), style = MaterialTheme.typography.bodySmall) }
                        }
                        items(state.myPayrollRecords, key = { it.id }) { rec ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(rec.periodCode, fontWeight = FontWeight.Bold)
                                        StatusPillCustom(rec.paymentStatus, if (rec.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) StatusVerifiedBg else StatusWarningBg, if (rec.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) StatusVerifiedFg else StatusWarningFg)
                                    }
                                    SalaryLine("Gross / Deductions", "₹${rec.grossSalary} / ₹${rec.totalDeductions}")
                                    SalaryLine("Net Salary", "₹${rec.netSalary}", bold = true)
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
private fun SalaryLine(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, color = if (bold) NavyPrimary else MaterialTheme.colorScheme.onSurface)
    }
}
