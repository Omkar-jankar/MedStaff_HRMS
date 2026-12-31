package com.example.presentation.payroll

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.EmployeeSalarySlipTab
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollWorkflowStatus
import com.example.models.SalarySlipConstants
import com.example.models.SalarySlipRecord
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
fun EmployeeSalarySlipScreen(
    state: SalarySlipUiState,
    onSelectTab: (EmployeeSalarySlipTab) -> Unit,
    onGeneratePreview: (PayrollEmployeeRecord) -> Unit,
    onCheckQrStatus: (SalarySlipRecord) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackClicked() }
    val finalizedRecords = state.myPayrollRecords.filter { SalarySlipFormatter.isRecordFinalizedForSlip(it) }
    val latest = finalizedRecords.firstOrNull()
    val latestSlip = latest?.let { rec -> state.mySlips.firstOrNull { it.employeePayrollId == rec.id && it.isLatestVersion } }

    Box(
        modifier = modifier.fillMaxSize().testTag("salary_slip_employee_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 640.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.testTag("salary_slip_emp_back")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.slip_emp_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.slip_storage_pending_notice), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MedicalTeal)
                state.progressText?.let { Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            }
            ScrollableTabRow(selectedTabIndex = state.employeeTab.ordinal, edgePadding = 12.dp) {
                EmployeeSalarySlipTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("slip_emp_tab_${tab.name.lowercase()}"),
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
                    EmployeeSalarySlipTab.CURRENT_SLIP -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.slip_current_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    if (latest == null) {
                                        Text(stringResource(R.string.slip_none_finalized), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("Period: ${latest.periodCode}", fontWeight = FontWeight.SemiBold)
                                            PayStatusChip(latest.onHold, latest.paymentStatus)
                                        }
                                        if (latestSlip != null) {
                                            Text("Slip No: ${latestSlip.slipNumber} (v${latestSlip.version}) | Generated: ${latestSlip.generatedDateIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        HorizontalDivider()
                                        SlipMetricRow("Gross Salary", SalarySlipFormatter.formatInrIndian(latest.grossSalary, latest.currency))
                                        SlipMetricRow("Total Deductions", SalarySlipFormatter.formatInrIndian(latest.totalDeductions, latest.currency))
                                        SlipMetricRow("Net Salary", SalarySlipFormatter.formatInrIndian(latest.netSalary, latest.currency), bold = true)
                                        Text(SalarySlipFormatter.amountToWordsIndian(latest.netSalary, latest.currency), style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                                        Text("Remote PDF backup: ${SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                                        Button(
                                            onClick = { onGeneratePreview(latest) },
                                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("slip_emp_preview_pdf_button"),
                                        ) {
                                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
                                            Text("  " + if (latestSlip == null) stringResource(R.string.slip_generate_preview) else stringResource(R.string.slip_regenerate_preview))
                                        }
                                        if (latestSlip != null && latestSlip.qrEnabled) {
                                            OutlinedButton(
                                                onClick = { onCheckQrStatus(latestSlip) },
                                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("slip_emp_qr_status_button"),
                                            ) {
                                                Icon(Icons.Outlined.QrCode2, contentDescription = null)
                                                Text("  " + stringResource(R.string.slip_qr_status_button))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    EmployeeSalarySlipTab.SALARY_HISTORY -> {
                        if (finalizedRecords.isEmpty()) {
                            item { Text(stringResource(R.string.slip_none_finalized), style = MaterialTheme.typography.bodySmall) }
                        }
                        items(finalizedRecords, key = { it.id }) { rec ->
                            val issued = state.mySlips.firstOrNull { it.employeePayrollId == rec.id && it.isLatestVersion }
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(rec.periodCode, fontWeight = FontWeight.Bold)
                                        PayStatusChip(rec.onHold, rec.paymentStatus)
                                    }
                                    SlipMetricRow("Gross / Deductions", "${SalarySlipFormatter.formatInrIndian(rec.grossSalary, rec.currency)} / ${SalarySlipFormatter.formatInrIndian(rec.totalDeductions, rec.currency)}")
                                    SlipMetricRow("Net Salary", SalarySlipFormatter.formatInrIndian(rec.netSalary, rec.currency), bold = true)
                                    if (issued != null) {
                                        Text("Slip ${issued.slipNumber} • v${issued.version} • ${issued.generatedDateIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    OutlinedButton(
                                        onClick = { onGeneratePreview(rec) },
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                    ) {
                                        Icon(if (issued != null) Icons.Outlined.Refresh else Icons.Outlined.PictureAsPdf, contentDescription = null)
                                        Text(if (issued != null) "  Preview / Regenerate PDF" else "  Generate PDF")
                                    }
                                }
                            }
                        }
                    }

                    EmployeeSalarySlipTab.PAYMENT_HISTORY -> {
                        item {
                            Text(
                                stringResource(R.string.slip_bank_transfer_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarningFg,
                            )
                        }
                        if (finalizedRecords.isEmpty()) {
                            item { Text(stringResource(R.string.slip_none_finalized), style = MaterialTheme.typography.bodySmall) }
                        }
                        items(finalizedRecords, key = { "pay_${it.id}" }) { rec ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(rec.periodCode, fontWeight = FontWeight.Bold)
                                        PayStatusChip(rec.onHold, rec.paymentStatus)
                                    }
                                    SlipMetricRow("Net Salary", SalarySlipFormatter.formatInrIndian(rec.netSalary, rec.currency), bold = true)
                                    SlipMetricRow("Paid Amount", SalarySlipFormatter.formatInrIndian(rec.paidAmount, rec.currency))
                                    rec.paidDateIso?.let { SlipMetricRow("Payment Date", it) }
                                    rec.holdReason?.let { Text("Hold Reason: $it", style = MaterialTheme.typography.bodySmall, color = StatusErrorFg) }
                                }
                            }
                        }
                    }

                    EmployeeSalarySlipTab.DOWNLOADS -> {
                        if (state.localDownloads.isEmpty()) {
                            item {
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(stringResource(R.string.slip_no_downloads), style = MaterialTheme.typography.bodySmall)
                                        Text(stringResource(R.string.slip_storage_pending_notice), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        items(state.localDownloads, key = { it.id }) { d ->
                            FoundationCard {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, tint = NavyPrimary)
                                    Column(Modifier.weight(1f)) {
                                        Text(d.fileName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                        Text("${d.slipNumber} (v${d.version}) • ${d.savedAtIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("Remote: ${d.storageStatus}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                                    }
                                    Icon(Icons.Outlined.Share, contentDescription = null, tint = MedicalTeal)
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
internal fun PayStatusChip(onHold: Boolean, rawStatus: String) {
    val label = if (onHold) "ON_HOLD" else rawStatus
    val bg = when {
        onHold -> StatusErrorBg
        rawStatus == PayrollWorkflowStatus.PAID.name -> StatusVerifiedBg
        else -> StatusWarningBg
    }
    val fg = when {
        onHold -> StatusErrorFg
        rawStatus == PayrollWorkflowStatus.PAID.name -> StatusVerifiedFg
        else -> StatusWarningFg
    }
    StatusPillCustom(label, bg, fg)
}

@Composable
internal fun SlipMetricRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = if (bold) NavyPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
