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
fun DesignationListScreen(
    designationsState: UiState<List<Designation>>,
    filteredDesignations: List<Designation>,
    departments: List<Department>,
    employeeCounts: Map<String, Int>,
    searchQuery: String,
    selectedFilter: OrgFilter,
    selectedDepartmentFilter: String?,
    pageLimit: Long,
    canManage: Boolean,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (OrgFilter) -> Unit,
    onDepartmentFilterSelected: (String?) -> Unit,
    onCreateClicked: () -> Unit,
    onDesignationClicked: (Designation) -> Unit,
    onLoadMoreClicked: () -> Unit,
    onRetryClicked: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val deptMap = remember(departments) { departments.associateBy { it.id } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("designation_list_screen"),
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
                            modifier = Modifier.testTag("desig_list_back_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                        }
                        Text(
                            text = stringResource(R.string.org_designations_title),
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
                                .testTag("desig_create_button"),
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
                    placeholder = { Text(stringResource(R.string.org_desig_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("desig_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OrgFilterChip(OrgFilter.ALL, stringResource(R.string.org_filter_all), selectedFilter, "desig", onFilterSelected)
                    OrgFilterChip(OrgFilter.ACTIVE, stringResource(R.string.org_filter_active), selectedFilter, "desig", onFilterSelected)
                    OrgFilterChip(OrgFilter.INACTIVE, stringResource(R.string.org_filter_inactive), selectedFilter, "desig", onFilterSelected)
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
                            selected = selectedDepartmentFilter.isNullOrBlank(),
                            onClick = { onDepartmentFilterSelected(null) },
                            label = { Text(stringResource(R.string.org_all_departments)) },
                            modifier = Modifier.testTag("desig_dept_filter_all"),
                        )
                        departments.forEach { dept ->
                            FilterChip(
                                selected = selectedDepartmentFilter == dept.id,
                                onClick = { onDepartmentFilterSelected(dept.id) },
                                label = { Text(dept.name) },
                                modifier = Modifier.testTag("desig_dept_filter_${dept.code}"),
                            )
                        }
                    }
                }
            }

            when (designationsState) {
                is UiState.Loading -> item { OrgLoadingCard() }
                is UiState.Error -> item { OrgErrorCard(designationsState.message, onRetryClicked) }
                is UiState.Success -> {
                    if (filteredDesignations.isEmpty()) {
                        item {
                            OrgEmptyCard(
                                icon = Icons.Outlined.WorkOutline,
                                title = stringResource(R.string.org_desig_empty_title),
                                desc = stringResource(R.string.org_desig_empty_desc),
                            )
                        }
                    } else {
                        items(filteredDesignations, key = { it.id.ifBlank { it.code } }) { desig ->
                            val deptName = deptMap[desig.departmentId]?.name ?: desig.departmentId
                            DesignationListCard(
                                desig = desig,
                                departmentName = deptName,
                                employeeCount = employeeCounts[desig.id] ?: 0,
                                onClick = { onDesignationClicked(desig) },
                            )
                        }
                        if (designationsState.data.size.toLong() >= pageLimit && pageLimit < 500L) {
                            item {
                                OutlinedButton(
                                    onClick = onLoadMoreClicked,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("desig_load_more_button"),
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
private fun DesignationListCard(
    desig: Designation,
    departmentName: String,
    employeeCount: Int,
    onClick: () -> Unit,
) {
    val active = desig.isActive()
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("desig_card_${desig.code}"),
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
                    Text(desig.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${desig.code} • ${desig.id}",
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(departmentName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = stringResource(R.string.org_emp_count_fmt, employeeCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun DesignationFormScreen(
    formState: DesignationFormState,
    departments: List<Department>,
    onUpdateForm: ((DesignationFormState) -> DesignationFormState) -> Unit,
    onSubmit: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val isEditing = !formState.editingId.isNullOrBlank()

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("designation_form_screen"),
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
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("desig_form_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(
                        text = stringResource(if (isEditing) R.string.org_desig_edit_title else R.string.org_desig_create_title),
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
                        DepartmentDropdownSelector(
                            departments = departments,
                            selectedDepartmentId = formState.departmentId,
                            onDepartmentSelected = { dept ->
                                onUpdateForm { it.copy(departmentId = dept.id, departmentError = null, submitError = null) }
                            },
                            errorText = formState.departmentError,
                            includeInactiveSelectedFallback = isEditing,
                        )
                        OutlinedTextField(
                            value = formState.name,
                            onValueChange = { v -> onUpdateForm { it.copy(name = v, nameError = null, submitError = null) } },
                            label = { Text(stringResource(R.string.org_desig_name_label)) },
                            isError = !formState.nameError.isNullOrBlank(),
                            supportingText = formState.nameError?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("desig_form_name_input"),
                        )
                        OutlinedTextField(
                            value = formState.code,
                            onValueChange = { v -> onUpdateForm { it.copy(code = v.uppercase(), codeError = null, submitError = null) } },
                            label = { Text(stringResource(R.string.org_desig_code_label)) },
                            isError = !formState.codeError.isNullOrBlank(),
                            supportingText = formState.codeError?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("desig_form_code_input"),
                        )
                        OutlinedTextField(
                            value = formState.description,
                            onValueChange = { v -> onUpdateForm { it.copy(description = v, submitError = null) } },
                            label = { Text(stringResource(R.string.org_description_label)) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("desig_form_desc_input"),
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
                                    modifier = Modifier.testTag("desig_form_active_switch"),
                                )
                            }
                        }
                        if (!formState.submitError.isNullOrBlank()) {
                            Text(
                                text = formState.submitError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("desig_form_error"),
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
                                .testTag("desig_form_submit_button"),
                        ) {
                            if (formState.isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(if (isEditing) R.string.org_save_changes else R.string.org_desig_create_action))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesignationDetailScreen(
    designation: Designation?,
    departmentName: String,
    employeeCount: Int,
    logsState: UiState<List<AuditLog>>,
    canManage: Boolean,
    isBusy: Boolean,
    onEditClicked: (Designation) -> Unit,
    onToggleActiveRequested: (designationId: String, targetActive: Boolean, reason: String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showConfirmDialog by remember { mutableStateOf(false) }
    var statusReason by remember { mutableStateOf("") }

    if (designation == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val active = designation.isActive()
    val targetActive = !active

    if (showConfirmDialog) {
        val message = if (targetActive) {
            stringResource(R.string.org_desig_activate_confirm_desc, designation.title)
        } else {
            OrgManagementPolicy.buildDesignationDeactivationWarning(
                designationTitle = designation.title,
                linkedEmployeeCount = employeeCount,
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
                        onToggleActiveRequested(designation.id, targetActive, statusReason)
                        statusReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.testTag("desig_confirm_status_button"),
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
            .testTag("designation_detail_screen"),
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
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("desig_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(
                        text = stringResource(R.string.org_desig_detail_title),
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
                            Icon(Icons.Outlined.WorkOutline, contentDescription = null, tint = PureWhite, modifier = Modifier.size(28.dp))
                            StatusPillCustom(
                                label = if (active) stringResource(R.string.org_status_active) else stringResource(R.string.org_status_inactive),
                                containerColor = if (active) StatusVerifiedBg else StatusErrorBg,
                                contentColor = if (active) StatusVerifiedFg else StatusErrorFg,
                            )
                        }
                        Text(designation.title, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(
                            "${designation.code} • ${designation.id}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                            color = PureWhite.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            item {
                OrgCountTile(Icons.Outlined.Badge, stringResource(R.string.org_employees_label), employeeCount, Modifier.fillMaxWidth())
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OrgDetailRow(stringResource(R.string.org_department_label), departmentName.ifBlank { designation.departmentId })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_description_label), designation.description?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_created_by_label), designation.createdByUid?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_created_at_label), DateTimeUtils.formatTimestamp(designation.createdAt))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.org_updated_at_label), DateTimeUtils.formatTimestamp(designation.updatedAt))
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
                                onClick = { onEditClicked(designation) },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("desig_edit_button"),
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
                                    .testTag("desig_toggle_status_button"),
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
