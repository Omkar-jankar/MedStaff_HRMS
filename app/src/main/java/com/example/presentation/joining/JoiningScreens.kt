package com.example.presentation.joining

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.core.UiState
import com.example.domain.usecase.JoiningProbationPolicy
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DocumentCategory
import com.example.models.Employee
import com.example.models.EmployeeDocument
import com.example.models.EmploymentType
import com.example.models.JoiningChecklistItem
import com.example.models.JoiningChecklistTemplate
import com.example.models.JoiningProbationDashboardStats
import com.example.models.JoiningRecord
import com.example.models.JoiningReportFilter
import com.example.models.JoiningStatus
import com.example.models.ProbationPolicy
import com.example.models.ProbationRecord
import com.example.models.ProbationStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgDetailRow
import com.example.presentation.org.OrgEmptyCard
import com.example.presentation.org.OrgErrorCard
import com.example.presentation.org.OrgLoadingCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun JoiningProbationDashboardScreen(
    joiningState: UiState<List<JoiningRecord>>,
    filteredRecords: List<JoiningRecord>,
    probationMap: Map<String, ProbationRecord>,
    stats: JoiningProbationDashboardStats,
    employees: List<Employee>,
    departments: List<Department>,
    filter: JoiningReportFilter,
    canManage: Boolean,
    isHospitalAdmin: Boolean,
    onSearchChanged: (String) -> Unit,
    onProbationFilterSelected: (ProbationStatus?) -> Unit,
    onDepartmentFilterSelected: (String?) -> Unit,
    onCreateJoiningForEmployee: (Employee) -> Unit,
    onRecordClicked: (JoiningRecord) -> Unit,
    onOpenProbation: (String) -> Unit,
    onOpenChecklistTemplates: () -> Unit,
    onOpenProbationPolicy: () -> Unit,
    onOpenReports: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var showPickEmployeeDialog by remember { mutableStateOf(false) }

    val existingEmployeeIds = remember(joiningState) {
        (joiningState as? UiState.Success)?.data?.map { it.employeeId }?.toSet().orEmpty()
    }
    val eligibleEmployees = remember(employees, existingEmployeeIds) {
        employees.filter { it.id !in existingEmployeeIds }
    }

    if (showPickEmployeeDialog) {
        AlertDialog(
            onDismissRequest = { showPickEmployeeDialog = false },
            title = { Text(stringResource(R.string.jp_select_employee_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (eligibleEmployees.isEmpty()) {
                        Text(stringResource(R.string.jp_no_eligible_employees))
                    } else {
                        eligibleEmployees.take(15).forEach { emp ->
                            OutlinedButton(
                                onClick = {
                                    showPickEmployeeDialog = false
                                    onCreateJoiningForEmployee(emp)
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("${emp.fullName} (${emp.employeeCode})")
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPickEmployeeDialog = false }) { Text(stringResource(R.string.sa_cancel)) }
            },
        )
    }

    Box(
        modifier = modifier.fillMaxSize().testTag("joining_probation_dashboard_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp).testTag("joining_dashboard_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBackClicked, modifier = Modifier.testTag("jp_back_button")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                        }
                        Text(stringResource(R.string.jp_dashboard_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    if (canManage) {
                        Button(
                            onClick = { showPickEmployeeDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp).testTag("jp_add_joining_button"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.org_add_short))
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JpStatCard(stringResource(R.string.jp_stat_new_joinings), stats.totalNewJoinings, Modifier.weight(1f))
                        JpStatCard(stringResource(R.string.jp_stat_checklist_pending), stats.joiningChecklistPending, Modifier.weight(1f))
                        JpStatCard(stringResource(R.string.jp_stat_on_probation), stats.employeesOnProbation, Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JpStatCard(stringResource(R.string.jp_stat_confirmation_due), stats.confirmationDue, Modifier.weight(1f))
                        JpStatCard(stringResource(R.string.jp_stat_extended), stats.probationExtended, Modifier.weight(1f))
                        JpStatCard(stringResource(R.string.jp_stat_confirmed), stats.confirmedEmployees, Modifier.weight(1f))
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (canManage) {
                        OutlinedButton(
                            onClick = onOpenChecklistTemplates,
                            modifier = Modifier.height(48.dp).testTag("jp_templates_button"),
                        ) {
                            Icon(Icons.Outlined.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.jp_checklist_templates_action))
                        }
                    }
                    if (isHospitalAdmin) {
                        OutlinedButton(
                            onClick = onOpenProbationPolicy,
                            modifier = Modifier.height(48.dp).testTag("jp_policy_button"),
                        ) {
                            Icon(Icons.Outlined.Policy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.jp_policy_action))
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenReports,
                        modifier = Modifier.height(48.dp).testTag("jp_reports_button"),
                    ) {
                        Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.jp_reports_action))
                    }
                }
            }

            item {
                Surface(color = StatusWarningBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.jp_notif_scheduler_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = filter.searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.jp_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("jp_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filter.probationStatus == null,
                        onClick = { onProbationFilterSelected(null) },
                        label = { Text(stringResource(R.string.org_filter_all)) },
                    )
                    ProbationStatus.entries.forEach { ps ->
                        FilterChip(
                            selected = filter.probationStatus == ps,
                            onClick = { onProbationFilterSelected(if (filter.probationStatus == ps) null else ps) },
                            label = { Text(ps.label) },
                        )
                    }
                }
            }

            if (departments.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = filter.departmentId == null,
                            onClick = { onDepartmentFilterSelected(null) },
                            label = { Text(stringResource(R.string.emp_all_departments)) },
                        )
                        departments.forEach { dept ->
                            FilterChip(
                                selected = filter.departmentId == dept.id,
                                onClick = { onDepartmentFilterSelected(if (filter.departmentId == dept.id) null else dept.id) },
                                label = { Text(dept.name) },
                            )
                        }
                    }
                }
            }

            when (joiningState) {
                is UiState.Loading -> item { OrgLoadingCard() }
                is UiState.Error -> item { OrgErrorCard(joiningState.message, {}) }
                is UiState.Success -> {
                    if (filteredRecords.isEmpty()) {
                        item {
                            OrgEmptyCard(
                                icon = Icons.Outlined.EventAvailable,
                                title = stringResource(R.string.jp_empty_title),
                                desc = stringResource(R.string.jp_empty_desc),
                            )
                        }
                    } else {
                        items(filteredRecords, key = { it.id }) { jr ->
                            val prob = probationMap[jr.employeeId]
                            val due = prob != null && JoiningProbationPolicy.isConfirmationDue(prob, todayIso)
                            JoiningListCard(
                                record = jr,
                                probation = prob,
                                isDue = due,
                                onClick = { onRecordClicked(jr) },
                                onOpenProbation = { onOpenProbation(jr.employeeId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JpStatCard(label: String, value: Int, modifier: Modifier = Modifier) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
private fun JoiningListCard(
    record: JoiningRecord,
    probation: ProbationRecord?,
    isDue: Boolean,
    onClick: () -> Unit,
    onOpenProbation: () -> Unit,
) {
    val probStatus = probation?.parsedStatus()
    val (bg, fg) = when {
        probStatus == ProbationStatus.CONFIRMED -> StatusVerifiedBg to StatusVerifiedFg
        isDue || probStatus == ProbationStatus.CONFIRMATION_DUE -> StatusErrorBg to StatusErrorFg
        probStatus == ProbationStatus.EXTENDED -> StatusWarningBg to StatusWarningFg
        else -> StatusVerifiedBg to StatusVerifiedFg
    }
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("jp_record_card_${record.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(record.employeeName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(record.employeeCode, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.primary)
                }
                if (probStatus != null) {
                    StatusPillCustom(
                        label = if (isDue && !probation.isConfirmed()) ProbationStatus.CONFIRMATION_DUE.label else probStatus.label,
                        containerColor = bg,
                        contentColor = fg,
                    )
                }
            }
            Text(
                text = "Joined: ${record.joiningDateIso} • Checklist: ${record.checklistCompletedCount}/${record.checklistTotalCount} • ${record.parsedStatus().label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (probation != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (probation.currentExpectedConfirmationDateIso.isNotBlank()) "Expected confirm: ${probation.currentExpectedConfirmationDateIso}" else "No probation",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onOpenProbation, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.jp_open_probation_action))
                    }
                }
            }
        }
    }
}

@Composable
fun JoiningFormScreen(
    employee: Employee,
    editingRecord: JoiningRecord?,
    departments: List<Department>,
    designations: List<Designation>,
    defaultProbationMonths: Int,
    isBusy: Boolean,
    onSubmit: (
        joiningDateIso: String,
        departmentId: String,
        designationId: String,
        employmentType: EmploymentType,
        reportingManagerName: String,
        probationApplicable: Boolean,
        joiningStatus: JoiningStatus,
        remarks: String,
        durationMonths: Int?,
    ) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val isEditing = editingRecord != null
    var joiningDate by remember { mutableStateOf(editingRecord?.joiningDateIso ?: employee.joiningDateIso) }
    var departmentId by remember { mutableStateOf(editingRecord?.departmentId ?: employee.departmentId) }
    var designationId by remember { mutableStateOf(editingRecord?.designationId ?: employee.designationId) }
    var employmentType by remember { mutableStateOf(editingRecord?.parsedEmploymentType() ?: employee.parsedEmploymentType()) }
    var managerName by remember { mutableStateOf(editingRecord?.reportingManagerName.orEmpty()) }
    var probationApplicable by remember { mutableStateOf(editingRecord?.probationApplicable ?: true) }
    var durationText by remember { mutableStateOf(defaultProbationMonths.toString()) }
    var joiningStatus by remember { mutableStateOf(editingRecord?.parsedStatus() ?: JoiningStatus.IN_PROGRESS) }
    var remarks by remember { mutableStateOf(editingRecord?.joiningRemarks.orEmpty()) }
    var formError by remember { mutableStateOf<String?>(null) }

    Box(modifier = modifier.fillMaxSize().testTag("joining_form_screen"), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(stringResource(if (isEditing) R.string.jp_edit_joining_title else R.string.jp_create_joining_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${employee.fullName} (${employee.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = joiningDate,
                            onValueChange = { joiningDate = it; formError = null },
                            label = { Text(stringResource(R.string.emp_joining_date_label)) },
                            placeholder = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("jp_form_date_input"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmploymentType.entries.forEach { t ->
                                FilterChip(selected = employmentType == t, onClick = { employmentType = t }, label = { Text(t.label) })
                            }
                        }
                        OutlinedTextField(
                            value = managerName,
                            onValueChange = { managerName = it },
                            label = { Text(stringResource(R.string.jp_reporting_manager_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.jp_probation_applicable_label), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = probationApplicable, onCheckedChange = { probationApplicable = it })
                        }
                        if (probationApplicable && !isEditing) {
                            OutlinedTextField(
                                value = durationText,
                                onValueChange = { durationText = it.filter { c -> c.isDigit() } },
                                label = { Text(stringResource(R.string.jp_probation_duration_months_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            JoiningStatus.entries.forEach { st ->
                                FilterChip(selected = joiningStatus == st, onClick = { joiningStatus = st }, label = { Text(st.label) })
                            }
                        }
                        OutlinedTextField(
                            value = remarks,
                            onValueChange = { remarks = it },
                            label = { Text(stringResource(R.string.jp_joining_remarks_label)) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        formError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Button(
                            onClick = {
                                if (!JoiningProbationPolicy.isValidIsoDate(joiningDate)) {
                                    formError = "Enter a valid joining date (YYYY-MM-DD)."
                                    return@Button
                                }
                                onSubmit(
                                    joiningDate.trim(),
                                    departmentId,
                                    designationId,
                                    employmentType,
                                    managerName.trim(),
                                    probationApplicable,
                                    joiningStatus,
                                    remarks.trim(),
                                    durationText.toIntOrNull(),
                                )
                            },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("jp_form_submit_button"),
                        ) {
                            Text(stringResource(if (isEditing) R.string.org_save_changes else R.string.jp_create_joining_action))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun JoiningDetailScreen(
    record: JoiningRecord,
    checklistState: UiState<List<JoiningChecklistItem>>,
    employeeDocuments: List<EmployeeDocument>,
    departmentName: String,
    designationName: String,
    canManage: Boolean,
    onEditClicked: () -> Unit,
    onOpenProbationClicked: () -> Unit,
    onToggleItem: (JoiningChecklistItem, Boolean, EmployeeDocument?, String) -> Unit,
    onAddCustomItem: (title: String, required: Boolean, linkedCategory: String?) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showAddItemDialog by remember { mutableStateOf(false) }
    var linkingItem by remember { mutableStateOf<JoiningChecklistItem?>(null) }

    if (showAddItemDialog) {
        var title by remember { mutableStateOf("") }
        var required by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddItemDialog = false },
            title = { Text(stringResource(R.string.jp_add_checklist_item_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(stringResource(R.string.jp_item_title_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.jp_required_label))
                        Switch(checked = required, onCheckedChange = { required = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.trim().length >= 2) {
                            onAddCustomItem(title.trim(), required, null)
                            showAddItemDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                ) { Text(stringResource(R.string.org_add_short)) }
            },
            dismissButton = { TextButton(onClick = { showAddItemDialog = false }) { Text(stringResource(R.string.sa_cancel)) } },
        )
    }

    linkingItem?.let { item ->
        AlertDialog(
            onDismissRequest = { linkingItem = null },
            title = { Text(stringResource(R.string.jp_link_document_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (employeeDocuments.isEmpty()) {
                        Text(stringResource(R.string.jp_no_docs_to_link))
                    } else {
                        employeeDocuments.take(10).forEach { doc ->
                            OutlinedButton(
                                onClick = {
                                    onToggleItem(item, true, doc, "Linked to ${doc.title}")
                                    linkingItem = null
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("${doc.title} (${doc.parsedCategory().label})")
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { linkingItem = null }) { Text(stringResource(R.string.sa_cancel)) } },
        )
    }

    Box(modifier = modifier.fillMaxSize().testTag("joining_detail_screen"), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(stringResource(R.string.jp_joining_detail_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = NavyPrimary, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(record.employeeName, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text("${record.employeeCode} • ${record.parsedStatus().label}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono), color = PureWhite.copy(alpha = 0.85f))
                        Text("Joined: ${record.joiningDateIso} • Checklist ${record.checklistCompletedCount}/${record.checklistTotalCount}", style = MaterialTheme.typography.bodySmall, color = PureWhite.copy(alpha = 0.85f))
                    }
                }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrgDetailRow(stringResource(R.string.emp_department_label), departmentName)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_designation_label), designationName)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_employment_type_label), record.parsedEmploymentType().label)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_reporting_manager_label), record.reportingManagerName ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_probation_applicable_label), if (record.probationApplicable) "Yes" else "No")
                        record.joiningRemarks?.takeIf { it.isNotBlank() }?.let {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            OrgDetailRow(stringResource(R.string.jp_joining_remarks_label), it)
                        }
                    }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canManage) {
                        OutlinedButton(onClick = onEditClicked, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.org_edit_action))
                        }
                    }
                    Button(
                        onClick = onOpenProbationClicked,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("jp_open_probation_detail_button"),
                    ) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.jp_probation_tab))
                    }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader(title = stringResource(R.string.jp_checklist_section_title))
                    if (canManage) {
                        TextButton(onClick = { showAddItemDialog = true }, modifier = Modifier.height(48.dp)) {
                            Text(stringResource(R.string.jp_add_item_short))
                        }
                    }
                }
            }
            when (checklistState) {
                is UiState.Loading -> item { OrgLoadingCard() }
                is UiState.Error -> item { OrgErrorCard(checklistState.message, {}) }
                is UiState.Success -> {
                    if (checklistState.data.isEmpty()) {
                        item { OrgEmptyCard(Icons.Outlined.Checklist, stringResource(R.string.jp_checklist_empty_title), stringResource(R.string.jp_checklist_empty_desc)) }
                    } else {
                        items(checklistState.data, key = { it.id }) { item ->
                            FoundationCard(modifier = Modifier.fillMaxWidth().testTag("jp_checklist_item_${item.id}")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = item.completed,
                                        enabled = canManage,
                                        onCheckedChange = { checked -> onToggleItem(item, checked, null, item.remarks.orEmpty()) },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title + if (item.required) " *" else "",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        item.linkedDocumentTitle?.let {
                                            Text("Doc: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (item.completed && !item.completedAtIso.isNullOrBlank()) {
                                            Text("Done ${item.completedAtIso}", style = MaterialTheme.typography.labelSmall, color = StatusVerifiedFg)
                                        }
                                    }
                                    if (canManage) {
                                        IconButton(onClick = { linkingItem = item }) {
                                            Icon(Icons.Outlined.Description, contentDescription = stringResource(R.string.jp_link_document_title))
                                        }
                                    }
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
fun ChecklistTemplatesScreen(
    templates: List<JoiningChecklistTemplate>,
    canManage: Boolean,
    onInitializeSuggested: () -> Unit,
    onSaveTemplate: (title: String, desc: String, required: Boolean, linkedCategory: String?) -> Unit,
    onToggleActive: (String, Boolean) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var required by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.jp_new_template_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(stringResource(R.string.jp_item_title_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(stringResource(R.string.org_desc_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.jp_required_label))
                        Switch(checked = required, onCheckedChange = { required = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.trim().length >= 2) {
                            onSaveTemplate(title.trim(), desc.trim(), required, DocumentCategory.OTHER_DOCUMENTS.name)
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                ) { Text(stringResource(R.string.org_add_short)) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.sa_cancel)) } },
        )
    }

    Box(modifier = modifier.fillMaxSize().testTag("checklist_templates_screen"), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back)) }
                        Text(stringResource(R.string.jp_checklist_templates_action), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    if (canManage) {
                        Button(onClick = { showAddDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.height(48.dp)) {
                            Text(stringResource(R.string.org_add_short))
                        }
                    }
                }
            }
            if (templates.isEmpty() && canManage) {
                item {
                    FoundationCard {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.jp_init_templates_desc), style = MaterialTheme.typography.bodySmall)
                            Button(onClick = onInitializeSuggested, colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite), modifier = Modifier.fillMaxWidth().height(48.dp).testTag("jp_init_templates_button")) {
                                Text(stringResource(R.string.jp_init_templates_action))
                            }
                        }
                    }
                }
            }
            items(templates, key = { it.id }) { tmpl ->
                FoundationCard {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tmpl.title + if (tmpl.required) " *" else "", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            if (tmpl.description.isNotBlank()) Text(tmpl.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (canManage) {
                            Switch(checked = tmpl.active, onCheckedChange = { onToggleActive(tmpl.id, it) })
                        }
                    }
                }
            }
        }
    }
}
