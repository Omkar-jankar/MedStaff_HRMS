package com.example.presentation.employees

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
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeFilter
import com.example.models.EmployeeRehireInput
import com.example.models.EmploymentType
import com.example.models.HrAccountStatus
import com.example.models.PhotoUploadStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgAuditLogsCard
import com.example.presentation.org.OrgDetailRow
import com.example.presentation.org.OrgEmptyCard
import com.example.presentation.org.OrgErrorCard
import com.example.presentation.org.OrgLoadingCard
import com.example.presentation.org.OrgSelectionFieldGroup
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import com.example.utils.DateTimeUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EmployeeListScreen(
    employeesState: UiState<List<Employee>>,
    filteredEmployees: List<Employee>,
    departments: List<Department>,
    designations: List<Designation>,
    searchQuery: String,
    selectedFilter: EmployeeFilter,
    selectedDepartmentId: String?,
    pageLimit: Long,
    canManage: Boolean,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (EmployeeFilter) -> Unit,
    onDepartmentFilterSelected: (String?) -> Unit,
    onCreateClicked: () -> Unit,
    onEmployeeClicked: (Employee) -> Unit,
    onLoadMoreClicked: () -> Unit,
    onRetryClicked: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    val deptMap = remember(departments) { departments.associateBy { it.id } }
    val desigMap = remember(designations) { designations.associateBy { it.id } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("employee_list_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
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
                        IconButton(
                            onClick = onBackClicked,
                            modifier = Modifier.testTag("emp_list_back_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.org_back),
                            )
                        }
                        Text(
                            text = stringResource(R.string.emp_list_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (canManage) {
                        Button(
                            onClick = onCreateClicked,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NavyPrimary,
                                contentColor = PureWhite,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("emp_create_button"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.emp_add_short))
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.emp_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emp_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EmpFilterChip(EmployeeFilter.ALL, stringResource(R.string.org_filter_all), selectedFilter, onFilterSelected)
                    EmpFilterChip(EmployeeFilter.ACTIVE, stringResource(R.string.org_filter_active), selectedFilter, onFilterSelected)
                    EmpFilterChip(EmployeeFilter.INACTIVE, stringResource(R.string.org_filter_inactive), selectedFilter, onFilterSelected)
                    EmpFilterChip(EmployeeFilter.PENDING_BACKEND, stringResource(R.string.emp_filter_pending_backend), selectedFilter, onFilterSelected)
                }
            }

            if (departments.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedDepartmentId.isNullOrBlank(),
                            onClick = { onDepartmentFilterSelected(null) },
                            label = { Text(stringResource(R.string.emp_filter_all_depts)) },
                            modifier = Modifier.testTag("emp_dept_chip_all"),
                        )
                        departments.forEach { dept ->
                            FilterChip(
                                selected = selectedDepartmentId == dept.id,
                                onClick = {
                                    onDepartmentFilterSelected(if (selectedDepartmentId == dept.id) null else dept.id)
                                },
                                label = { Text(dept.code.ifBlank { dept.name }) },
                                modifier = Modifier.testTag("emp_dept_chip_${dept.id}"),
                            )
                        }
                    }
                }
            }

            when (employeesState) {
                is UiState.Loading -> item { OrgLoadingCard() }
                is UiState.Error -> item { OrgErrorCard(employeesState.message, onRetryClicked) }
                is UiState.Success -> {
                    if (filteredEmployees.isEmpty()) {
                        item {
                            OrgEmptyCard(
                                icon = Icons.Outlined.Badge,
                                title = stringResource(R.string.emp_empty_title),
                                desc = stringResource(R.string.emp_empty_desc),
                            )
                        }
                    } else {
                        items(filteredEmployees, key = { it.id.ifBlank { it.employeeCode } }) { emp ->
                            val deptName = deptMap[emp.departmentId]?.name ?: emp.departmentId.ifBlank { "—" }
                            val desigName = desigMap[emp.designationId]?.title ?: emp.designationId.ifBlank { "—" }
                            EmployeeListCard(
                                employee = emp,
                                departmentName = deptName,
                                designationName = desigName,
                                onClick = { onEmployeeClicked(emp) },
                            )
                        }
                        if (employeesState.data.size.toLong() >= pageLimit && pageLimit < 300L) {
                            item {
                                OutlinedButton(
                                    onClick = onLoadMoreClicked,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("emp_load_more_button"),
                                ) {
                                    Text(stringResource(R.string.org_load_more))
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
private fun EmpFilterChip(
    filter: EmployeeFilter,
    label: String,
    selected: EmployeeFilter,
    onSelect: (EmployeeFilter) -> Unit,
) {
    FilterChip(
        selected = selected == filter,
        onClick = { onSelect(filter) },
        label = { Text(label) },
        modifier = Modifier.testTag("emp_filter_chip_${filter.name.lowercase()}"),
    )
}

@Composable
private fun EmployeeListCard(
    employee: Employee,
    departmentName: String,
    designationName: String,
    onClick: () -> Unit,
) {
    val active = employee.isRecordActive()
    val pendingBackend = employee.parsedProvisioningStatus() == HrAccountStatus.PENDING_BACKEND
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("emp_card_${employee.employeeCode}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = employee.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = employee.employeeCode,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusPillCustom(
                        label = if (active) stringResource(R.string.org_status_active) else stringResource(R.string.org_status_inactive),
                        containerColor = if (active) StatusVerifiedBg else StatusErrorBg,
                        contentColor = if (active) StatusVerifiedFg else StatusErrorFg,
                    )
                    if (pendingBackend) {
                        StatusPillCustom(
                            label = stringResource(R.string.emp_status_pending_backend),
                            containerColor = StatusWarningBg,
                            contentColor = StatusWarningFg,
                        )
                    }
                }
            }
            Text(
                text = "$departmentName • $designationName",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val contactLine = listOfNotNull(
                employee.mobileNormalized?.takeIf { it.isNotBlank() } ?: employee.phone?.takeIf { it.isNotBlank() },
                employee.employmentType?.takeIf { it.isNotBlank() },
            ).joinToString(" • ")
            if (contactLine.isNotBlank()) {
                Text(
                    text = contactLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun EmployeeDetailScreen(
    employee: Employee?,
    departments: List<Department>,
    designations: List<Designation>,
    logsState: UiState<List<AuditLog>>,
    canManage: Boolean,
    isBusy: Boolean,
    onEditClicked: (Employee) -> Unit,
    onToggleActiveRequested: (employeeId: String, targetActive: Boolean, reason: String) -> Unit,
    onRehireRequested: (employeeId: String, input: EmployeeRehireInput) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
    canViewDocuments: Boolean = false,
    onOpenDocuments: (Employee) -> Unit = {},
    onOpenIdCard: (Employee) -> Unit = {},
    canManageJoiningProbation: Boolean = false,
    onOpenJoiningProbation: (Employee) -> Unit = {},
) {
    BackHandler(onBack = onBackClicked)
    var showStatusDialog by remember { mutableStateOf(false) }
    var statusReason by remember { mutableStateOf("") }
    var showRehireDialog by remember { mutableStateOf(false) }

    if (employee == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val active = employee.isRecordActive()
    val targetActive = !active
    val deptName = remember(departments, employee.departmentId) {
        departments.firstOrNull { it.id == employee.departmentId }?.let { "${it.name} (${it.code})" }
            ?: employee.departmentId.ifBlank { "—" }
    }
    val desigName = remember(designations, employee.designationId) {
        designations.firstOrNull { it.id == employee.designationId }?.let { "${it.title} (${it.code})" }
            ?: employee.designationId.ifBlank { "—" }
    }
    val pendingBackend = employee.parsedProvisioningStatus() == HrAccountStatus.PENDING_BACKEND
    val photoPending = employee.parsedPhotoStatus() == PhotoUploadStatus.PENDING_STORAGE

    if (showStatusDialog) {
        AlertDialog(
            onDismissRequest = { showStatusDialog = false },
            title = {
                Text(stringResource(if (targetActive) R.string.org_activate_title else R.string.org_deactivate_title))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(
                            if (targetActive) R.string.emp_activate_confirm_desc else R.string.emp_deactivate_confirm_desc,
                            employee.fullName,
                            employee.employeeCode,
                        ),
                    )
                    OutlinedTextField(
                        value = statusReason,
                        onValueChange = { statusReason = it },
                        label = { Text(stringResource(R.string.org_reason_optional_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStatusDialog = false
                        onToggleActiveRequested(employee.id, targetActive, statusReason)
                        statusReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.testTag("emp_confirm_status_button"),
                ) {
                    Text(stringResource(if (targetActive) R.string.org_activate_action else R.string.org_deactivate_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStatusDialog = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    if (showRehireDialog) {
        EmployeeRehireDialog(
            employee = employee,
            departments = departments,
            designations = designations,
            onDismiss = { showRehireDialog = false },
            onConfirm = { input ->
                showRehireDialog = false
                onRehireRequested(employee.id, input)
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("employee_detail_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("emp_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(
                        text = stringResource(R.string.emp_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = NavyPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Badge, contentDescription = null, tint = PureWhite, modifier = Modifier.size(28.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPillCustom(
                                    label = if (active) stringResource(R.string.org_status_active) else stringResource(R.string.org_status_inactive),
                                    containerColor = if (active) StatusVerifiedBg else StatusErrorBg,
                                    contentColor = if (active) StatusVerifiedFg else StatusErrorFg,
                                )
                                if (pendingBackend) {
                                    StatusPillCustom(
                                        label = stringResource(R.string.emp_status_pending_backend),
                                        containerColor = StatusWarningBg,
                                        contentColor = StatusWarningFg,
                                    )
                                }
                            }
                        }
                        Text(employee.fullName, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(
                            employee.employeeCode,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                            color = PureWhite.copy(alpha = 0.9f),
                        )
                        Text(
                            "$deptName • $desigName",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            if (pendingBackend) {
                item {
                    Surface(
                        color = StatusWarningBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emp_pending_backend_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.emp_pending_backend_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StatusWarningFg,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = stringResource(R.string.emp_pending_backend_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusWarningFg,
                                )
                            }
                        }
                    }
                }
            }

            if (photoPending) {
                item {
                    FoundationCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.emp_photo_local_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.emp_photo_pending_storage_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPillCustom(
                                label = stringResource(R.string.emp_photo_pending_storage),
                                containerColor = StatusWarningBg,
                                contentColor = StatusWarningFg,
                            )
                        }
                    }
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OrgDetailRow(stringResource(R.string.emp_id_label), employee.employeeCode)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_mobile_label), employee.mobileNormalized ?: employee.phone.orEmpty().ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_email_label), employee.emailLower ?: employee.email.orEmpty().ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_dob_label), employee.dateOfBirthIso?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_gender_label), employee.parsedGender()?.label ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_address_label), employee.address?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_joining_date_label), employee.joiningDateIso.ifBlank { "—" })
                        employee.rejoinedAtIso?.takeIf { it.isNotBlank() }?.let { rejoined ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            OrgDetailRow(stringResource(R.string.emp_rejoined_at_label), rejoined)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_type_label), employee.parsedEmploymentType().label)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_salary_ref_label), employee.salaryStructureRef?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.emp_login_status_label), if (employee.loginActive) stringResource(R.string.org_status_active) else stringResource(R.string.emp_login_disabled_pending))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_created_at_label), DateTimeUtils.formatTimestamp(employee.createdAt))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_updated_at_label), DateTimeUtils.formatTimestamp(employee.updatedAt))
                    }
                }
            }

            if (canViewDocuments) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.doc_employee_section_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onOpenDocuments(employee) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("emp_open_documents_button"),
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.doc_open_action))
                                }
                                OutlinedButton(
                                    onClick = { onOpenIdCard(employee) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("emp_open_id_card_button"),
                                ) {
                                    Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.id_open_action))
                                }
                            }
                            if (canManageJoiningProbation) {
                                OutlinedButton(
                                    onClick = { onOpenJoiningProbation(employee) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("emp_open_joining_probation_button"),
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.jp_manage_action))
                                }
                            }
                        }
                    }
                }
            }

            if (canManage) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onEditClicked(employee) },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("emp_edit_button"),
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.org_edit_action))
                            }
                            if (!active) {
                                Button(
                                    onClick = { showRehireDialog = true },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("emp_rehire_button"),
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.emp_rehire_action))
                                }
                            }
                            OutlinedButton(
                                onClick = { showStatusDialog = true },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("emp_toggle_status_button"),
                            ) {
                                Icon(
                                    if (targetActive) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(if (targetActive) R.string.org_activate_action else R.string.org_deactivate_action))
                            }
                            Text(
                                text = stringResource(R.string.emp_no_delete_policy_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (employee.rehireHistory.isNotEmpty()) {
                item { SectionHeader(title = stringResource(R.string.emp_rehire_history_title)) }
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            employee.rehireHistory.forEachIndexed { idx, entry ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(entry, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.org_recent_activity_title)) }
            item { OrgAuditLogsCard(logsState = logsState) }
        }
    }
}

@Composable
fun EmployeeRehireDialog(
    employee: Employee,
    departments: List<Department>,
    designations: List<Designation>,
    onDismiss: () -> Unit,
    onConfirm: (EmployeeRehireInput) -> Unit,
) {
    val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var rejoinDate by remember { mutableStateOf(todayIso) }
    var deptId by remember { mutableStateOf("") }
    var desigId by remember { mutableStateOf("") }
    var employmentType by remember { mutableStateOf(employee.parsedEmploymentType()) }
    var salaryRef by remember { mutableStateOf(employee.salaryStructureRef.orEmpty()) }
    var note by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.emp_rehire_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.emp_rehire_dialog_desc, employee.fullName, employee.employeeCode),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = rejoinDate,
                    onValueChange = { rejoinDate = it; errorMsg = null },
                    label = { Text(stringResource(R.string.emp_rejoin_date_label)) },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emp_rehire_date_input"),
                )
                OrgSelectionFieldGroup(
                    departments = departments,
                    designations = designations,
                    selectedDepartmentId = deptId,
                    selectedDesignationId = desigId,
                    onSelectionChanged = { d, g ->
                        deptId = d
                        desigId = g
                        errorMsg = null
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmploymentType.entries.forEach { type ->
                        FilterChip(
                            selected = employmentType == type,
                            onClick = { employmentType = type },
                            label = { Text(type.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = salaryRef,
                    onValueChange = { salaryRef = it },
                    label = { Text(stringResource(R.string.emp_salary_ref_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.org_reason_optional_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (deptId.isBlank() || desigId.isBlank()) {
                        errorMsg = "Select an active department and designation."
                        return@Button
                    }
                    onConfirm(
                        EmployeeRehireInput(
                            rejoinDateIso = rejoinDate.trim(),
                            departmentId = deptId,
                            designationId = desigId,
                            employmentType = employmentType,
                            salaryStructureRef = salaryRef.trim(),
                            note = note.trim(),
                        ),
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.testTag("emp_rehire_confirm_button"),
            ) {
                Text(stringResource(R.string.emp_rehire_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sa_cancel))
            }
        },
    )
}
