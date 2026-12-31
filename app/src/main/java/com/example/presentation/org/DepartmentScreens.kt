package com.example.presentation.org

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
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WorkOutline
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
import com.example.domain.usecase.OrgManagementPolicy
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.DepartmentEmployeeCount
import com.example.models.Designation
import com.example.models.OrgFilter
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.utils.DateTimeUtils

@Composable
fun DepartmentListScreen(
    departmentsState: UiState<List<Department>>,
    filteredDepartments: List<Department>,
    departmentCounts: Map<String, DepartmentEmployeeCount>,
    searchQuery: String,
    selectedFilter: OrgFilter,
    pageLimit: Long,
    canManage: Boolean,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (OrgFilter) -> Unit,
    onCreateClicked: () -> Unit,
    onDepartmentClicked: (Department) -> Unit,
    onLoadMoreClicked: () -> Unit,
    onRetryClicked: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("department_list_screen"),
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
                            modifier = Modifier.testTag("dept_list_back_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                        }
                        Text(
                            text = stringResource(R.string.org_departments_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (canManage) {
                        Button(
                            onClick = onCreateClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("dept_create_button"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.org_add_short))
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.org_dept_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dept_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrgFilterChip(OrgFilter.ALL, stringResource(R.string.org_filter_all), selectedFilter, "dept", onFilterSelected)
                    OrgFilterChip(OrgFilter.ACTIVE, stringResource(R.string.org_filter_active), selectedFilter, "dept", onFilterSelected)
                    OrgFilterChip(OrgFilter.INACTIVE, stringResource(R.string.org_filter_inactive), selectedFilter, "dept", onFilterSelected)
                }
            }

            when (departmentsState) {
                is UiState.Loading -> item { OrgLoadingCard() }
                is UiState.Error -> item { OrgErrorCard(departmentsState.message, onRetryClicked) }
                is UiState.Success -> {
                    if (filteredDepartments.isEmpty()) {
                        item {
                            OrgEmptyCard(
                                icon = Icons.Outlined.Apartment,
                                title = stringResource(R.string.org_dept_empty_title),
                                desc = stringResource(R.string.org_dept_empty_desc),
                            )
                        }
                    } else {
                        items(filteredDepartments, key = { it.id.ifBlank { it.code } }) { dept ->
                            val stats = departmentCounts[dept.id]
                            DepartmentListCard(
                                dept = dept,
                                employeeCount = stats?.employeeCount ?: 0,
                                designationCount = stats?.designationCount ?: 0,
                                onClick = { onDepartmentClicked(dept) },
                            )
                        }
                        if (departmentsState.data.size.toLong() >= pageLimit && pageLimit < 300L) {
                            item {
                                OutlinedButton(
                                    onClick = onLoadMoreClicked,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("dept_load_more_button"),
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
private fun DepartmentListCard(
    dept: Department,
    employeeCount: Int,
    designationCount: Int,
    onClick: () -> Unit,
) {
    val active = dept.isActive()
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("dept_card_${dept.code}"),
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(dept.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${dept.code} • ${dept.id}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                StatusPillCustom(
                    label = if (active) stringResource(R.string.org_status_active) else stringResource(R.string.org_status_inactive),
                    containerColor = if (active) StatusVerifiedBg else StatusErrorBg,
                    contentColor = if (active) StatusVerifiedFg else StatusErrorFg,
                )
            }
            if (!dept.description.isNullOrBlank()) {
                Text(
                    text = dept.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.org_emp_count_fmt, employeeCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.org_desig_count_fmt, designationCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun DepartmentFormScreen(
    formState: DepartmentFormState,
    onUpdateForm: ((DepartmentFormState) -> DepartmentFormState) -> Unit,
    onSubmit: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val isEditing = !formState.editingId.isNullOrBlank()

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("department_form_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("dept_form_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(
                        text = stringResource(if (isEditing) R.string.org_dept_edit_title else R.string.org_dept_create_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = formState.name,
                            onValueChange = { v -> onUpdateForm { it.copy(name = v, nameError = null, submitError = null) } },
                            label = { Text(stringResource(R.string.org_dept_name_label)) },
                            isError = !formState.nameError.isNullOrBlank(),
                            supportingText = formState.nameError?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dept_form_name_input"),
                        )
                        OutlinedTextField(
                            value = formState.code,
                            onValueChange = { v -> onUpdateForm { it.copy(code = v.uppercase(), codeError = null, submitError = null) } },
                            label = { Text(stringResource(R.string.org_dept_code_label)) },
                            isError = !formState.codeError.isNullOrBlank(),
                            supportingText = formState.codeError?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dept_form_code_input"),
                        )
                        OutlinedTextField(
                            value = formState.description,
                            onValueChange = { v -> onUpdateForm { it.copy(description = v, submitError = null) } },
                            label = { Text(stringResource(R.string.org_description_label)) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dept_form_desc_input"),
                        )
                        OutlinedTextField(
                            value = formState.headEmployeeId,
                            onValueChange = { v -> onUpdateForm { it.copy(headEmployeeId = v, submitError = null) } },
                            label = { Text(stringResource(R.string.org_dept_head_optional_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dept_form_head_input"),
                        )
                        if (!isEditing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.org_initial_active_label), style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = formState.active,
                                    onCheckedChange = { checked -> onUpdateForm { it.copy(active = checked) } },
                                    modifier = Modifier.testTag("dept_form_active_switch"),
                                )
                            }
                        }
                        if (!formState.submitError.isNullOrBlank()) {
                            Text(
                                text = formState.submitError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("dept_form_error"),
                            )
                        }
                        Button(
                            onClick = onSubmit,
                            enabled = !formState.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dept_form_submit_button"),
                        ) {
                            if (formState.isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(if (isEditing) R.string.org_save_changes else R.string.org_dept_create_action))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DepartmentDetailScreen(
    department: Department?,
    designations: List<Designation>,
    employeeCount: Int,
    logsState: UiState<List<AuditLog>>,
    canManageDepartment: Boolean,
    canManageDesignation: Boolean,
    isBusy: Boolean,
    onEditClicked: (Department) -> Unit,
    onToggleActiveRequested: (departmentId: String, targetActive: Boolean, reason: String) -> Unit,
    onViewDesignationsClicked: (String) -> Unit,
    onCreateDesignationClicked: (String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showConfirmDialog by remember { mutableStateOf(false) }
    var statusReason by remember { mutableStateOf("") }

    if (department == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val active = department.isActive()
    val targetActive = !active
    val linkedDesignations = remember(designations, department.id) {
        designations.filter { it.departmentId == department.id }
    }
    val activeLinkedDesignations = remember(linkedDesignations) {
        linkedDesignations.filter { it.isActive() }
    }

    if (showConfirmDialog) {
        val message = if (targetActive) {
            stringResource(R.string.org_dept_activate_confirm_desc, department.name)
        } else {
            OrgManagementPolicy.buildDepartmentDeactivationWarning(
                departmentName = department.name,
                linkedEmployeeCount = employeeCount,
                linkedDesignationCount = linkedDesignations.size,
            )
        }
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = {
                Text(stringResource(if (targetActive) R.string.org_activate_title else R.string.org_deactivate_title))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(message)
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
                        showConfirmDialog = false
                        onToggleActiveRequested(department.id, targetActive, statusReason)
                        statusReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.testTag("dept_confirm_status_button"),
                ) {
                    Text(stringResource(if (targetActive) R.string.org_activate_action else R.string.org_deactivate_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("department_detail_screen"),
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
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("dept_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(
                        text = stringResource(R.string.org_dept_detail_title),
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
                            Icon(Icons.Outlined.Apartment, contentDescription = null, tint = PureWhite, modifier = Modifier.size(28.dp))
                            StatusPillCustom(
                                label = if (active) stringResource(R.string.org_status_active) else stringResource(R.string.org_status_inactive),
                                containerColor = if (active) StatusVerifiedBg else StatusErrorBg,
                                contentColor = if (active) StatusVerifiedFg else StatusErrorFg,
                            )
                        }
                        Text(department.name, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(
                            "${department.code} • ${department.id}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                            color = PureWhite.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OrgCountTile(Icons.Outlined.Badge, stringResource(R.string.org_employees_label), employeeCount, Modifier.weight(1f))
                    OrgCountTile(Icons.Outlined.WorkOutline, stringResource(R.string.org_active_designations_label), activeLinkedDesignations.size, Modifier.weight(1f))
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
                        OrgDetailRow(stringResource(R.string.org_description_label), department.description?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_dept_head_label), department.headEmployeeId?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_created_by_label), department.createdByUid?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_created_at_label), DateTimeUtils.formatTimestamp(department.createdAt))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_updated_at_label), DateTimeUtils.formatTimestamp(department.updatedAt))
                    }
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onViewDesignationsClicked(department.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dept_view_designations_button"),
                        ) {
                            Icon(Icons.Outlined.WorkOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.org_view_dept_designations_fmt, linkedDesignations.size))
                        }
                        if (canManageDesignation && active) {
                            Button(
                                onClick = { onCreateDesignationClicked(department.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("dept_add_designation_button"),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.org_desig_create_action))
                            }
                        }
                        if (canManageDepartment) {
                            OutlinedButton(
                                onClick = { onEditClicked(department) },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("dept_edit_button"),
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.org_edit_action))
                            }
                            OutlinedButton(
                                onClick = { showConfirmDialog = true },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("dept_toggle_status_button"),
                            ) {
                                Icon(
                                    if (targetActive) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(if (targetActive) R.string.org_activate_action else R.string.org_deactivate_action))
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.org_recent_activity_title))
            }
            item {
                OrgAuditLogsCard(logsState = logsState)
            }
        }
    }
}

@Composable
internal fun OrgFilterChip(
    filter: OrgFilter,
    label: String,
    selected: OrgFilter,
    prefix: String,
    onSelect: (OrgFilter) -> Unit,
) {
    FilterChip(
        selected = selected == filter,
        onClick = { onSelect(filter) },
        label = { Text(label) },
        modifier = Modifier.testTag("${prefix}_filter_chip_${filter.name.lowercase()}"),
    )
}

@Composable
internal fun OrgLoadingCard() {
    FoundationCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.org_loading))
        }
    }
}

@Composable
internal fun OrgErrorCard(message: String, onRetryClicked: () -> Unit) {
    FoundationCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(message, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onRetryClicked, modifier = Modifier.height(48.dp)) {
                Text(stringResource(R.string.sa_refresh_button))
            }
        }
    }
}

@Composable
internal fun OrgEmptyCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, desc: String) {
    FoundationCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun OrgCountTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    FoundationCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column {
                Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun OrgDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun OrgAuditLogsCard(logsState: UiState<List<AuditLog>>) {
    FoundationCard {
        when (logsState) {
            is UiState.Loading -> Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.org_loading))
            }
            is UiState.Error -> Text(logsState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            is UiState.Success -> {
                if (logsState.data.isEmpty()) {
                    Text(
                        text = stringResource(R.string.org_no_activity),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Column {
                        logsState.data.forEachIndexed { idx, log ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(log.action, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text(DateTimeUtils.formatTimestamp(log.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
