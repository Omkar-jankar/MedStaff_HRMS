package com.example.presentation.payroll

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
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
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.PayrollAdminTab
import com.example.models.PayrollApprovalMode
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollPeriod
import com.example.models.PayrollPeriodStatus
import com.example.models.PayrollReportType
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.SalaryCalcType
import com.example.models.SalaryComponentCategory
import com.example.models.SuggestedSalaryComponentNames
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
fun AdminPayrollDashboardScreen(
    state: PayrollUiState,
    onSelectTab: (PayrollAdminTab) -> Unit,
    onUpdateSearch: (String) -> Unit,
    onUpdatePolicyForm: (com.example.models.PayrollPolicyFormInput) -> Unit,
    onSavePolicy: () -> Unit,
    onUpdateComponentForm: (com.example.models.SalaryComponentFormInput) -> Unit,
    onSaveComponent: () -> Unit,
    onToggleComponentActive: (com.example.models.SalaryComponent) -> Unit,
    onUpdateStructureForm: (com.example.models.SalaryStructureFormInput) -> Unit,
    onSaveStructure: () -> Unit,
    onUpdatePeriodForm: (com.example.models.PayrollPeriodFormInput) -> Unit,
    onCreatePeriod: () -> Unit,
    onSelectPeriod: (String) -> Unit,
    onUpdatePeriodStatus: (PayrollPeriod, PayrollPeriodStatus, String) -> Unit,
    onSelectRun: (String) -> Unit,
    onPreviewGenerate: () -> Unit,
    onConfirmGenerate: () -> Unit,
    onDismissPreview: () -> Unit,
    onSubmitRun: (PayrollRun) -> Unit,
    onVerifyRun: (PayrollRun, String) -> Unit,
    onApproveRun: (PayrollRun, String) -> Unit,
    onRejectRun: (PayrollRun, String) -> Unit,
    onFinalizeRun: (PayrollRun) -> Unit,
    onHoldSalary: (PayrollEmployeeRecord, String, String) -> Unit,
    onReleaseSalary: (PayrollEmployeeRecord, String) -> Unit,
    onMarkPaid: (PayrollEmployeeRecord) -> Unit,
    onSelectReportType: (PayrollReportType) -> Unit,
    onExportCsv: () -> Unit,
    onDismissCsv: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBackClicked() }
    var rejectTarget by remember { mutableStateOf<PayrollRun?>(null) }
    var holdTarget by remember { mutableStateOf<PayrollEmployeeRecord?>(null) }
    var remarksText by remember { mutableStateOf("") }
    var reasonText by remember { mutableStateOf("") }
    var finalizeTarget by remember { mutableStateOf<PayrollRun?>(null) }

    Box(
        modifier = modifier.fillMaxSize().testTag("payroll_admin_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 840.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackClicked, modifier = Modifier.testTag("payroll_admin_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.pay_admin_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.pay_backend_disclosure), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            state.message?.let {
                Text(it, color = StatusVerifiedFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            ScrollableTabRow(selectedTabIndex = state.adminTab.ordinal, edgePadding = 12.dp) {
                PayrollAdminTab.entries.forEach { tab ->
                    Tab(
                        selected = state.adminTab == tab,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("payroll_tab_${tab.name.lowercase()}"),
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
                    PayrollAdminTab.DASHBOARD -> {
                        item {
                            val k = state.kpis
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.pay_kpi_section_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_total_emp), k.totalEmployees.toString(), Modifier.weight(1f))
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_generated), k.payrollGenerated.toString(), Modifier.weight(1f))
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_pending_appr), k.pendingApprovals.toString(), Modifier.weight(1f))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_gross), "₹${k.totalGross}", Modifier.weight(1f))
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_deductions), "₹${k.totalDeductions}", Modifier.weight(1f))
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_net), "₹${k.totalNet}", Modifier.weight(1f))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_on_hold), k.salaryOnHold.toString(), Modifier.weight(1f))
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_pay_pending), k.paymentPending.toString(), Modifier.weight(1f))
                                    PayrollKpiTile(stringResource(R.string.pay_kpi_paid), k.paidEmployees.toString(), Modifier.weight(1f))
                                }
                            }
                        }
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.pay_policy_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(stringResource(R.string.pay_statutory_disclaimer), style = MaterialTheme.typography.bodySmall, color = StatusWarningFg)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        PayrollApprovalMode.entries.forEach { m ->
                                            FilterChip(
                                                selected = state.policyForm.approvalMode == m,
                                                onClick = { onUpdatePolicyForm(state.policyForm.copy(approvalMode = m)) },
                                                label = { Text(m.name.replace("_", " ")) },
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = state.policyForm.workingDaysBasisText,
                                        onValueChange = { onUpdatePolicyForm(state.policyForm.copy(workingDaysBasisText = it)) },
                                        label = { Text(stringResource(R.string.pay_working_days_basis)) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.pay_sod_toggle), style = MaterialTheme.typography.bodySmall)
                                        Switch(checked = state.policyForm.requireSeparationOfDuties, onCheckedChange = { onUpdatePolicyForm(state.policyForm.copy(requireSeparationOfDuties = it)) })
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.pay_include_ot_toggle), style = MaterialTheme.typography.bodySmall)
                                        Switch(checked = state.policyForm.includeApprovedOt, onCheckedChange = { onUpdatePolicyForm(state.policyForm.copy(includeApprovedOt = it)) })
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.pay_deduct_unpaid_leave_toggle), style = MaterialTheme.typography.bodySmall)
                                        Switch(checked = state.policyForm.deductUnpaidLeave, onCheckedChange = { onUpdatePolicyForm(state.policyForm.copy(deductUnpaidLeave = it)) })
                                    }
                                    Button(
                                        onClick = onSavePolicy,
                                        enabled = state.access.isAdmin,
                                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("payroll_save_policy_button"),
                                    ) { Text(stringResource(R.string.pay_save_policy)) }
                                }
                            }
                        }
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(stringResource(R.string.pay_loan_status_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(stringResource(R.string.pay_loan_status_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    PayrollAdminTab.COMPONENTS -> {
                        if (state.access.isAdmin || state.access.canManageComponents) {
                            item {
                                val f = state.componentForm
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.pay_add_component_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = f.code, onValueChange = { onUpdateComponentForm(f.copy(code = it)) }, label = { Text("Code (e.g. HRA)") }, modifier = Modifier.weight(1f).testTag("pay_comp_code_input"))
                                            OutlinedTextField(value = f.name, onValueChange = { onUpdateComponentForm(f.copy(name = it)) }, label = { Text("Name") }, modifier = Modifier.weight(1.4f).testTag("pay_comp_name_input"))
                                        }
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            val suggestions = if (f.category == SalaryComponentCategory.EARNING) SuggestedSalaryComponentNames.EARNINGS else SuggestedSalaryComponentNames.DEDUCTIONS
                                            suggestions.take(5).forEach { s ->
                                                FilterChip(selected = f.name == s, onClick = { onUpdateComponentForm(f.copy(name = s)) }, label = { Text(s) })
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SalaryComponentCategory.entries.forEach { cat ->
                                                FilterChip(selected = f.category == cat, onClick = { onUpdateComponentForm(f.copy(category = cat)) }, label = { Text(cat.label) })
                                            }
                                        }
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            SalaryCalcType.entries.forEach { ct ->
                                                FilterChip(selected = f.calculationType == ct, onClick = { onUpdateComponentForm(f.copy(calculationType = ct)) }, label = { Text(ct.label) })
                                            }
                                        }
                                        when (f.calculationType) {
                                            SalaryCalcType.FIXED_AMOUNT -> OutlinedTextField(value = f.fixedAmountText, onValueChange = { onUpdateComponentForm(f.copy(fixedAmountText = it)) }, label = { Text("Amount (INR)") }, modifier = Modifier.fillMaxWidth())
                                            SalaryCalcType.PERCENTAGE_OF_BASIC, SalaryCalcType.PERCENTAGE_OF_GROSS -> OutlinedTextField(value = f.percentageValueText, onValueChange = { onUpdateComponentForm(f.copy(percentageValueText = it)) }, label = { Text("Percentage (%)") }, modifier = Modifier.fillMaxWidth())
                                            SalaryCalcType.FORMULA -> OutlinedTextField(value = f.formulaExpression, onValueChange = { onUpdateComponentForm(f.copy(formulaExpression = it)) }, label = { Text("Formula (e.g. BASIC * 0.12)") }, modifier = Modifier.fillMaxWidth())
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = f.taxable, onCheckedChange = { onUpdateComponentForm(f.copy(taxable = it)) })
                                                Text("Taxable", style = MaterialTheme.typography.bodySmall)
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = f.recurring, onCheckedChange = { onUpdateComponentForm(f.copy(recurring = it)) })
                                                Text("Recurring", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                        Button(onClick = onSaveComponent, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pay_save_component_button")) {
                                            Text(stringResource(R.string.pay_save_component))
                                        }
                                    }
                                }
                            }
                        }
                        items(state.components, key = { it.id }) { c ->
                            FoundationCard {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${c.code} · ${c.name}", fontWeight = FontWeight.SemiBold)
                                        Text("${c.category} · ${c.calculationType} · v${c.version}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            when (c.parsedCalcType()) {
                                                SalaryCalcType.FIXED_AMOUNT -> "₹${c.fixedAmount}"
                                                SalaryCalcType.PERCENTAGE_OF_BASIC, SalaryCalcType.PERCENTAGE_OF_GROSS -> "${c.percentageValue}%"
                                                SalaryCalcType.FORMULA -> c.formulaExpression
                                            },
                                            style = MaterialTheme.typography.labelMedium, color = NavyPrimary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        StatusPillCustom(if (c.active) "ACTIVE" else "INACTIVE", if (c.active) StatusVerifiedBg else StatusErrorBg, if (c.active) StatusVerifiedFg else StatusErrorFg)
                                        if (state.access.isAdmin || state.access.canManageComponents) {
                                            TextButton(onClick = { onToggleComponentActive(c) }, modifier = Modifier.height(48.dp)) {
                                                Text(if (c.active) "Deactivate" else "Activate")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PayrollAdminTab.STRUCTURES -> {
                        if (state.access.isAdmin || state.access.canManageStructures) {
                            item {
                                val f = state.structureForm
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.pay_assign_structure_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        OutlinedTextField(value = f.structureName, onValueChange = { onUpdateStructureForm(f.copy(structureName = it)) }, label = { Text("Structure Name") }, modifier = Modifier.fillMaxWidth())
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = f.basicSalaryText, onValueChange = { onUpdateStructureForm(f.copy(basicSalaryText = it)) }, label = { Text("Basic Salary (INR)") }, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = f.effectiveFromIso, onValueChange = { onUpdateStructureForm(f.copy(effectiveFromIso = it)) }, label = { Text("From YYYY-MM-DD") }, modifier = Modifier.weight(1f))
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = f.isTemplate, onCheckedChange = { onUpdateStructureForm(f.copy(isTemplate = it)) })
                                            Text("Save as reusable template", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (!f.isTemplate) {
                                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                state.employees.filter { it.isRecordActive() }.take(20).forEach { emp ->
                                                    FilterChip(selected = f.employeeId == emp.id, onClick = { onUpdateStructureForm(f.copy(employeeId = emp.id)) }, label = { Text("${emp.employeeCode} ${emp.fullName.substringBefore(' ')}") })
                                                }
                                            }
                                        }
                                        Text("Select Components:", style = MaterialTheme.typography.labelMedium)
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            state.components.filter { it.active }.forEach { c ->
                                                val sel = c.id in f.selectedComponentIds
                                                FilterChip(
                                                    selected = sel,
                                                    onClick = {
                                                        val next = if (sel) f.selectedComponentIds - c.id else f.selectedComponentIds + c.id
                                                        onUpdateStructureForm(f.copy(selectedComponentIds = next))
                                                    },
                                                    label = { Text("${c.code} (${c.category.first()})") },
                                                )
                                            }
                                        }
                                        Button(onClick = onSaveStructure, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                            Text(stringResource(R.string.pay_save_structure))
                                        }
                                    }
                                }
                            }
                        }
                        items(state.structures, key = { it.id }) { s ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(s.structureName, fontWeight = FontWeight.SemiBold)
                                        StatusPillCustom(if (s.isTemplate) "TEMPLATE" else s.status, if (s.isActive()) StatusVerifiedBg else StatusWarningBg, if (s.isActive()) StatusVerifiedFg else StatusWarningFg)
                                    }
                                    if (!s.isTemplate) Text("${s.employeeCode} · ${s.employeeName}", style = MaterialTheme.typography.bodySmall)
                                    Text("Basic ₹${s.basicSalary} | Gross ₹${s.grossSalary} | Ded ₹${s.estimatedDeductions} | Net ₹${s.estimatedNetSalary}", style = MaterialTheme.typography.labelMedium, color = NavyPrimary)
                                    Text("Effective: ${s.effectiveFromIso}..${s.effectiveToIso.ifBlank { "Open" }} · v${s.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    PayrollAdminTab.PERIODS -> {
                        if (state.access.isAdmin) {
                            item {
                                val f = state.periodForm
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.pay_create_period_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = f.periodCode, onValueChange = { onUpdatePeriodForm(f.copy(periodCode = it)) }, label = { Text("Code (YYYY-MM)") }, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = f.periodName, onValueChange = { onUpdatePeriodForm(f.copy(periodName = it)) }, label = { Text("Period Name") }, modifier = Modifier.weight(1.3f))
                                        }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = f.startDateIso, onValueChange = { onUpdatePeriodForm(f.copy(startDateIso = it)) }, label = { Text("Start YYYY-MM-DD") }, modifier = Modifier.weight(1f))
                                            OutlinedTextField(value = f.endDateIso, onValueChange = { onUpdatePeriodForm(f.copy(endDateIso = it)) }, label = { Text("End YYYY-MM-DD") }, modifier = Modifier.weight(1f))
                                        }
                                        OutlinedTextField(value = f.paymentDateIso, onValueChange = { onUpdatePeriodForm(f.copy(paymentDateIso = it)) }, label = { Text("Payment Date (optional)") }, modifier = Modifier.fillMaxWidth())
                                        Button(onClick = onCreatePeriod, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                            Text(stringResource(R.string.pay_create_period))
                                        }
                                    }
                                }
                            }
                        }
                        items(state.periods, key = { it.id }) { p ->
                            FoundationCard {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${p.periodCode} · ${p.periodName}", fontWeight = FontWeight.SemiBold)
                                        Text("${p.startDateIso} to ${p.endDateIso} (${p.timezoneId})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        StatusPillCustom(p.status, if (p.parsedStatus() == PayrollPeriodStatus.OPEN) StatusVerifiedBg else StatusWarningBg, if (p.parsedStatus() == PayrollPeriodStatus.OPEN) StatusVerifiedFg else StatusWarningFg)
                                        if (state.access.isAdmin && p.parsedStatus() == PayrollPeriodStatus.OPEN) {
                                            TextButton(onClick = { onUpdatePeriodStatus(p, PayrollPeriodStatus.LOCKED, "Locked by Admin") }, modifier = Modifier.height(48.dp)) {
                                                Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp))
                                                Text(" Lock")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PayrollAdminTab.RUNS -> {
                        item {
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.pay_generate_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        state.periods.forEach { p ->
                                            FilterChip(selected = state.selectedPeriod?.id == p.id, onClick = { onSelectPeriod(p.id) }, label = { Text(p.periodCode) })
                                        }
                                    }
                                    if (state.access.isAdmin || state.access.canGenerate) {
                                        Button(
                                            onClick = onPreviewGenerate,
                                            colors = ButtonDefaults.buttonColors(containerColor = MedicalTeal, contentColor = PureWhite),
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pay_preview_generate_button"),
                                        ) {
                                            Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                                            Text(" ${stringResource(R.string.pay_preview_generate)}")
                                        }
                                    }
                                }
                            }
                        }
                        items(state.runs, key = { it.id }) { run ->
                            val st = run.parsedStatus()
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${run.periodCode} (v${run.version})", fontWeight = FontWeight.Bold)
                                        StatusPillCustom(run.status, if (st.isLockedOrFinal || st == PayrollWorkflowStatus.APPROVED) StatusVerifiedBg else if (st == PayrollWorkflowStatus.REJECTED) StatusErrorBg else StatusWarningBg, if (st.isLockedOrFinal || st == PayrollWorkflowStatus.APPROVED) StatusVerifiedFg else if (st == PayrollWorkflowStatus.REJECTED) StatusErrorFg else StatusWarningFg)
                                    }
                                    Text("${run.employeeCount} emp | Failed: ${run.failedCount} | Gross ₹${run.totalGross} | Net ₹${run.totalNet}", style = MaterialTheme.typography.bodySmall)
                                    Text("Workflow: ${run.approvalModeSnapshot} · ${run.validationStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { onSelectRun(run.id) }, modifier = Modifier.height(48.dp)) { Text("View Employees") }
                                        if (st == PayrollWorkflowStatus.CALCULATED) {
                                            Button(onClick = { onSubmitRun(run) }, modifier = Modifier.height(48.dp)) { Text("Submit") }
                                        }
                                        if (st == PayrollWorkflowStatus.PENDING_HR_VERIFICATION && (state.access.isAdmin || state.access.canVerify)) {
                                            Button(onClick = { onVerifyRun(run, "HR verified") }, modifier = Modifier.height(48.dp)) { Text("HR Verify") }
                                        }
                                        if (st in setOf(PayrollWorkflowStatus.PENDING_HR_VERIFICATION, PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL) && (state.access.isAdmin || state.access.canApprove)) {
                                            Button(onClick = { onApproveRun(run, "Approved") }, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.height(48.dp)) { Text("Approve") }
                                        }
                                        if (!st.isLockedOrFinal && st != PayrollWorkflowStatus.REJECTED && (state.access.isAdmin || state.access.canApprove || state.access.canVerify)) {
                                            OutlinedButton(onClick = { rejectTarget = run; remarksText = "" }, modifier = Modifier.height(48.dp)) { Text("Reject") }
                                        }
                                        if (st == PayrollWorkflowStatus.APPROVED && (state.access.isAdmin || state.access.canApprove)) {
                                            Button(onClick = { finalizeTarget = run }, colors = ButtonDefaults.buttonColors(containerColor = MedicalTeal, contentColor = PureWhite), modifier = Modifier.height(48.dp)) { Text("Finalize") }
                                        }
                                    }
                                }
                            }
                        }
                        if (state.selectedRunEmployees.isNotEmpty()) {
                            item {
                                OutlinedTextField(value = state.searchQuery, onValueChange = onUpdateSearch, label = { Text("Search employees in selected run") }, modifier = Modifier.fillMaxWidth())
                            }
                            items(state.filteredRunEmployees, key = { it.employeeId }) { rec ->
                                FoundationCard {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${rec.employeeCode} · ${rec.employeeName}", fontWeight = FontWeight.SemiBold)
                                            StatusPillCustom(if (rec.onHold) "ON_HOLD" else rec.paymentStatus, if (rec.onHold) StatusErrorBg else if (rec.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) StatusVerifiedBg else StatusWarningBg, if (rec.onHold) StatusErrorFg else if (rec.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) StatusVerifiedFg else StatusWarningFg)
                                        }
                                        Text("Gross ₹${rec.grossSalary} | Ded ₹${rec.totalDeductions} | Net ₹${rec.netSalary} | OT ₹${rec.otEarnings}", style = MaterialTheme.typography.labelMedium, color = NavyPrimary)
                                        Text("Payable ${rec.payableDays}d | Leave U:${rec.unpaidLeaveDays} P:${rec.paidLeaveDays} | OD: ${rec.outdoorDutyDays}d", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (!rec.onHold && (state.access.isAdmin || state.access.canManageHolds)) {
                                                OutlinedButton(onClick = { holdTarget = rec; reasonText = ""; remarksText = "" }, modifier = Modifier.height(48.dp)) { Text("Hold") }
                                            }
                                            if (rec.onHold && (state.access.isAdmin || state.access.canManageHolds)) {
                                                Button(onClick = { onReleaseSalary(rec, "Released") }, modifier = Modifier.height(48.dp)) { Text("Release") }
                                            }
                                            if (!rec.onHold && rec.parsedPaymentStatus() != PayrollWorkflowStatus.PAID && state.access.isAdmin) {
                                                Button(onClick = { onMarkPaid(rec) }, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.height(48.dp)) { Text("Mark Paid") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PayrollAdminTab.HOLDS -> {
                        if (state.holds.isEmpty()) {
                            item { Text(stringResource(R.string.pay_no_holds), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        items(state.holds, key = { it.id }) { h ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${h.action} · ${h.employeeCode} ${h.employeeName} (${h.periodCode})", fontWeight = FontWeight.SemiBold)
                                    Text("Reason: ${h.reason}", style = MaterialTheme.typography.bodySmall)
                                    Text("Original Net: ₹${h.originalNetSalary} · By ${h.actorLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    PayrollAdminTab.REPORTS -> {
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PayrollReportType.entries.forEach { rt ->
                                    FilterChip(selected = state.reportType == rt, onClick = { onSelectReportType(rt) }, label = { Text(rt.label) }, modifier = Modifier.testTag("pay_report_chip_${rt.name.lowercase()}"))
                                }
                            }
                        }
                        item {
                            Button(onClick = onExportCsv, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pay_export_csv_button")) {
                                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp))
                                Text(" ${stringResource(R.string.pay_export_csv)}")
                            }
                        }
                        items(state.reportRows) { row ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text("${row.col1} · ${row.col2}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text("${row.col3} | ${row.col4} | ${row.col5}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    PayrollAdminTab.AUDIT -> {
                        items(state.audit, key = { it.id }) { a ->
                            FoundationCard {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(a.action, fontWeight = FontWeight.SemiBold, color = NavyPrimary, style = MaterialTheme.typography.labelLarge)
                                    Text(a.summary, style = MaterialTheme.typography.bodySmall)
                                    Text("${a.actorRole} · ${a.actorLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showPreviewDialog) {
        AlertDialog(
            onDismissRequest = onDismissPreview,
            title = { Text("Payroll Generation Preview") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Eligible Employees: ${state.previewRecords.size} | Failed: ${state.previewFailed.size}", fontWeight = FontWeight.SemiBold)
                    if (state.previewFailed.isNotEmpty()) {
                        Text("Failed / Skipped:", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        state.previewFailed.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                    if (state.previewWarnings.isNotEmpty()) {
                        Text("Warnings (${state.previewWarnings.size}):", fontWeight = FontWeight.SemiBold)
                        state.previewWarnings.take(8).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                    HorizontalDivider()
                    state.previewRecords.take(15).forEach { r ->
                        Text("${r.employeeCode}: Gross ₹${r.grossSalary} - Ded ₹${r.totalDeductions} = Net ₹${r.netSalary}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { Button(onClick = onConfirmGenerate, enabled = state.previewRecords.isNotEmpty()) { Text("Generate Run") } },
            dismissButton = { TextButton(onClick = onDismissPreview) { Text("Cancel") } },
        )
    }

    rejectTarget?.let { run ->
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            title = { Text("Reject Payroll (${run.periodCode})") },
            text = { OutlinedTextField(value = remarksText, onValueChange = { remarksText = it }, label = { Text("Mandatory rejection remarks") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { onRejectRun(run, remarksText); rejectTarget = null }) { Text("Reject") } },
            dismissButton = { TextButton(onClick = { rejectTarget = null }) { Text("Cancel") } },
        )
    }

    finalizeTarget?.let { run ->
        AlertDialog(
            onDismissRequest = { finalizeTarget = null },
            title = { Text("Finalize & Lock Payroll?") },
            text = { Text("Once finalized, ${run.periodCode} (${run.employeeCount} employees, Net ₹${run.totalNet}) becomes immutable. Any later correction requires an adjustment reference.") },
            confirmButton = { Button(onClick = { onFinalizeRun(run); finalizeTarget = null }) { Text("Finalize") } },
            dismissButton = { TextButton(onClick = { finalizeTarget = null }) { Text("Cancel") } },
        )
    }

    holdTarget?.let { rec ->
        AlertDialog(
            onDismissRequest = { holdTarget = null },
            title = { Text("Hold Salary · ${rec.employeeCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = reasonText, onValueChange = { reasonText = it }, label = { Text("Mandatory hold reason") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remarksText, onValueChange = { remarksText = it }, label = { Text("Remarks (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { onHoldSalary(rec, reasonText, remarksText); holdTarget = null }) { Text("Place Hold") } },
            dismissButton = { TextButton(onClick = { holdTarget = null }) { Text("Cancel") } },
        )
    }

    state.csvPreview?.let { csv ->
        AlertDialog(
            onDismissRequest = onDismissCsv,
            title = { Text("CSV Export Preview (Sanitized)") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(csv, style = MaterialTheme.typography.bodySmall) } },
            confirmButton = { TextButton(onClick = onDismissCsv) { Text("Close") } },
        )
    }
}

@Composable
private fun PayrollKpiTile(label: String, value: String, modifier: Modifier = Modifier) {
    FoundationCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NavyPrimary, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
