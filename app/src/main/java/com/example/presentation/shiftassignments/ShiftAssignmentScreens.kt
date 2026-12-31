package com.example.presentation.shiftassignments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.models.BulkAssignmentResult
import com.example.models.Department
import com.example.models.Employee
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFilter
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentStatus
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftDefinition
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgEmptyCard
import com.example.presentation.org.OrgErrorCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
internal fun AssignmentTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    action: @Composable (() -> Unit)? = null,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("sa_back_button")) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.shift_back))
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            action?.invoke()
        }
    }
}

@Composable
fun ShiftAssignmentWorkspaceScreen(
    assignments: List<ShiftAssignment>,
    departments: List<Department>,
    shifts: List<ShiftDefinition>,
    filter: ShiftAssignmentFilter,
    canManage: Boolean,
    errorMessage: String?,
    onSearchChanged: (String) -> Unit,
    onStatusFilterSelected: (ShiftAssignmentStatus?) -> Unit,
    onDepartmentFilterSelected: (String?) -> Unit,
    onShiftFilterSelected: (String?) -> Unit,
    onAssignClicked: () -> Unit,
    onBulkAssignClicked: () -> Unit,
    onCalendarClicked: () -> Unit,
    onEditClicked: (ShiftAssignment) -> Unit,
    onHistoryClicked: (ShiftAssignment) -> Unit,
    onCancelConfirmed: (ShiftAssignment, String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
    conflictCount: Int = 0,
    showReviewConflicts: Boolean = true,
    onReviewConflicts: () -> Unit = {},
) {
    BackHandler(onBack = onBackClicked)
    var cancelTarget by remember { mutableStateOf<ShiftAssignment?>(null) }
    var cancelReason by remember { mutableStateOf("") }

    cancelTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text(stringResource(R.string.sa_cancel_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sa_cancel_dialog_body, target.shiftCode, target.employeeName))
                    OutlinedTextField(
                        value = cancelReason,
                        onValueChange = { cancelReason = it },
                        label = { Text(stringResource(R.string.shift_reason_optional)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("sa_cancel_reason_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCancelConfirmed(target, cancelReason)
                        cancelTarget = null
                        cancelReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusErrorFg, contentColor = PureWhite),
                    modifier = Modifier.testTag("sa_cancel_confirm_button"),
                ) {
                    Text(stringResource(R.string.sa_cancel_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { cancelTarget = null }) { Text(stringResource(R.string.shift_cancel)) }
            },
        )
    }

    val activeCount = assignments.count { it.parsedStatus() == ShiftAssignmentStatus.ACTIVE }
    val cancelledCount = assignments.count { it.parsedStatus() == ShiftAssignmentStatus.CANCELLED }

    Column(modifier = modifier.fillMaxSize()) {
        AssignmentTopBar(
            title = stringResource(R.string.sa_workspace_title),
            subtitle = stringResource(R.string.sa_workspace_subtitle),
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("sa_workspace_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                item { OrgErrorCard(message = errorMessage, onRetryClicked = {}) }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AssignmentStatTile(stringResource(R.string.shift_stat_total), assignments.size.toString(), StatusReadyBg, StatusReadyFg, Modifier.weight(1f))
                    AssignmentStatTile(stringResource(R.string.shift_stat_active), activeCount.toString(), StatusVerifiedBg, StatusVerifiedFg, Modifier.weight(1f))
                    AssignmentStatTile(stringResource(R.string.sa_status_cancelled), cancelledCount.toString(), StatusWarningBg, StatusWarningFg, Modifier.weight(1f))
                }
            }

            if (conflictCount > 0) {
                item {
                    Surface(
                        color = StatusWarningBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("sa_calendar_conflict_banner"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$conflictCount holiday/weekly-off conflict(s)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StatusWarningFg,
                                modifier = Modifier.weight(1f),
                            )
                            if (showReviewConflicts) {
                                TextButton(onClick = onReviewConflicts, modifier = Modifier.testTag("sa_review_conflicts_button")) {
                                    Text("Review", color = StatusWarningFg)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canManage) {
                        Button(
                            onClick = onAssignClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("sa_assign_button"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.sa_assign_action))
                        }
                        OutlinedButton(
                            onClick = onBulkAssignClicked,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("sa_bulk_assign_button"),
                        ) {
                            Icon(Icons.Outlined.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.sa_bulk_action))
                        }
                    }
                    OutlinedButton(
                        onClick = onCalendarClicked,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp).testTag("sa_calendar_button"),
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = stringResource(R.string.sa_calendar_action))
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = filter.searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.sa_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("sa_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(selected = filter.status == null, onClick = { onStatusFilterSelected(null) }, label = { Text(stringResource(R.string.shift_filter_all)) })
                    ShiftAssignmentStatus.entries.forEach { st ->
                        FilterChip(selected = filter.status == st, onClick = { onStatusFilterSelected(st) }, label = { Text(st.label) })
                    }
                }
            }

            if (departments.isNotEmpty() || shifts.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = filter.departmentId == null && filter.shiftId == null,
                            onClick = {
                                onDepartmentFilterSelected(null)
                                onShiftFilterSelected(null)
                            },
                            label = { Text(stringResource(R.string.emp_all_departments)) },
                        )
                        departments.forEach { d ->
                            FilterChip(selected = filter.departmentId == d.id, onClick = { onDepartmentFilterSelected(d.id) }, label = { Text(d.name) })
                        }
                        shifts.forEach { s ->
                            FilterChip(selected = filter.shiftId == s.id, onClick = { onShiftFilterSelected(s.id) }, label = { Text(s.shiftCode) })
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sa_list_title)) }

            if (assignments.isEmpty()) {
                item {
                    OrgEmptyCard(
                        icon = Icons.Outlined.CalendarMonth,
                        title = stringResource(R.string.sa_list_title),
                        desc = stringResource(R.string.sa_empty_list),
                    )
                }
            } else {
                items(assignments, key = { it.id }) { a ->
                    AssignmentCard(
                        assignment = a,
                        canManage = canManage,
                        onEdit = { onEditClicked(a) },
                        onCancel = { cancelTarget = a },
                        onHistory = { onHistoryClicked(a) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AssignmentStatTile(
    label: String,
    value: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(color = containerColor, shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = contentColor)
            Text(label, style = MaterialTheme.typography.labelSmall, color = contentColor)
        }
    }
}

@Composable
internal fun AssignmentCard(
    assignment: ShiftAssignment,
    canManage: Boolean,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onHistory: () -> Unit,
) {
    FoundationCard(modifier = Modifier.fillMaxWidth().testTag("sa_item_${assignment.id}")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(assignment.employeeName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("${assignment.employeeCode} · ${assignment.shiftCode} (${assignment.shiftName})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPillCustom(
                    label = assignment.parsedStatus().label,
                    containerColor = when (assignment.parsedStatus()) {
                        ShiftAssignmentStatus.ACTIVE -> StatusVerifiedBg
                        ShiftAssignmentStatus.CANCELLED -> StatusErrorBg
                        ShiftAssignmentStatus.COMPLETED -> StatusReadyBg
                    },
                    contentColor = when (assignment.parsedStatus()) {
                        ShiftAssignmentStatus.ACTIVE -> StatusVerifiedFg
                        ShiftAssignmentStatus.CANCELLED -> StatusErrorFg
                        ShiftAssignmentStatus.COMPLETED -> StatusReadyFg
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = ShiftAssignmentPolicy.effectiveShiftWindowLabel(assignment),
                    fontFamily = JetBrainsMono,
                    style = MaterialTheme.typography.bodyMedium,
                    color = NavyPrimary,
                    fontWeight = FontWeight.Medium,
                )
                if (assignment.overnight) {
                    StatusPillCustom(
                        label = stringResource(R.string.shift_overnight_badge),
                        containerColor = MedicalTealContainer,
                        contentColor = OnMedicalTealContainer,
                    )
                }
            }
            Text(
                text = "${assignment.startDateIso} → ${assignment.endDateIso} · ${assignment.parsedType().label}",
                style = MaterialTheme.typography.bodySmall,
                color = MedicalTeal,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canManage && assignment.isActive()) {
                    OutlinedButton(
                        onClick = onEdit,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.sa_edit_action))
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Outlined.Block, contentDescription = null, tint = StatusErrorFg, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.sa_cancel_action), color = StatusErrorFg)
                    }
                }
                TextButton(
                    onClick = onHistory,
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.shift_history_action))
                }
            }
        }
    }
}

@Composable
fun ShiftAssignmentFormScreen(
    editing: ShiftAssignment?,
    preselectedDateIso: String?,
    todayIso: String,
    activeEmployees: List<Employee>,
    activeShifts: List<ShiftDefinition>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (ShiftAssignmentFormInput) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var selectedEmpId by remember(editing) { mutableStateOf(editing?.employeeId ?: activeEmployees.firstOrNull()?.id.orEmpty()) }
    var selectedShiftId by remember(editing) { mutableStateOf(editing?.shiftId ?: activeShifts.firstOrNull()?.id.orEmpty()) }
    var type by remember(editing) { mutableStateOf(editing?.parsedType() ?: ShiftAssignmentType.DAILY) }
    var startDate by remember(editing, preselectedDateIso) { mutableStateOf(editing?.startDateIso ?: preselectedDateIso ?: todayIso) }
    var endDate by remember(editing, preselectedDateIso) { mutableStateOf(editing?.endDateIso ?: preselectedDateIso ?: todayIso) }
    var notes by remember(editing) { mutableStateOf(editing?.notes.orEmpty()) }
    var reason by remember(editing) { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        AssignmentTopBar(
            title = if (editing == null) stringResource(R.string.sa_create_title) else stringResource(R.string.sa_edit_title),
            subtitle = editing?.employeeName,
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("sa_form_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                item { OrgErrorCard(message = errorMessage, onRetryClicked = {}) }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.sa_employee_label), style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeEmployees.forEach { emp ->
                                FilterChip(
                                    selected = selectedEmpId == emp.id,
                                    enabled = editing == null,
                                    onClick = { selectedEmpId = emp.id },
                                    label = { Text("${emp.fullName} (${emp.employeeCode})") },
                                )
                            }
                        }
                        Text(stringResource(R.string.sa_shift_label), style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeShifts.forEach { sh ->
                                FilterChip(
                                    selected = selectedShiftId == sh.id,
                                    onClick = { selectedShiftId = sh.id },
                                    label = { Text("${sh.shiftCode} (${sh.startTimeLocal}–${sh.endTimeLocal})") },
                                )
                            }
                        }
                        Text(stringResource(R.string.sa_type_label), style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShiftAssignmentType.entries.forEach { t ->
                                FilterChip(
                                    selected = type == t,
                                    onClick = {
                                        type = t
                                        endDate = ShiftAssignmentPolicy.resolveEndDateForType(startDate, t, "")
                                    },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = startDate,
                                onValueChange = {
                                    startDate = it
                                    if (type == ShiftAssignmentType.DAILY) endDate = it
                                },
                                label = { Text(stringResource(R.string.sa_start_date_label)) },
                                placeholder = { Text("2026-12-26") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("sa_start_date_input"),
                            )
                            OutlinedTextField(
                                value = endDate,
                                onValueChange = { endDate = it },
                                label = { Text(stringResource(R.string.sa_end_date_label)) },
                                placeholder = { Text("2026-12-26") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("sa_end_date_input"),
                            )
                        }
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text(stringResource(R.string.sa_notes_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text(stringResource(R.string.shift_reason_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                onSubmit(
                                    ShiftAssignmentFormInput(
                                        employeeId = selectedEmpId,
                                        shiftId = selectedShiftId,
                                        startDateIso = startDate,
                                        endDateIso = endDate,
                                        assignmentType = type,
                                        notes = notes,
                                        reason = reason,
                                    ),
                                )
                            },
                            enabled = !saving && selectedEmpId.isNotBlank() && selectedShiftId.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sa_save_button"),
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (saving) stringResource(R.string.shift_saving) else stringResource(R.string.sa_save_action))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BulkShiftAssignmentScreen(
    todayIso: String,
    activeEmployees: List<Employee>,
    activeShifts: List<ShiftDefinition>,
    departments: List<Department>,
    saving: Boolean,
    bulkResult: BulkAssignmentResult?,
    errorMessage: String?,
    onSubmit: (List<String>, String, String, String, ShiftAssignmentType, String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var selectedDeptId by remember { mutableStateOf<String?>(null) }
    var selectedShiftId by remember { mutableStateOf(activeShifts.firstOrNull()?.id.orEmpty()) }
    var type by remember { mutableStateOf(ShiftAssignmentType.WEEKLY) }
    var startDate by remember { mutableStateOf(todayIso) }
    var endDate by remember { mutableStateOf(ShiftAssignmentPolicy.resolveEndDateForType(todayIso, ShiftAssignmentType.WEEKLY, "")) }
    var notes by remember { mutableStateOf("") }
    val selectedEmpIds = remember { mutableStateListOf<String>() }

    val deptFilteredEmployees = remember(activeEmployees, selectedDeptId) {
        if (selectedDeptId.isNullOrBlank()) activeEmployees else activeEmployees.filter { it.departmentId == selectedDeptId }
    }

    Column(modifier = modifier.fillMaxSize()) {
        AssignmentTopBar(
            title = stringResource(R.string.sa_bulk_title),
            subtitle = stringResource(R.string.sa_bulk_subtitle),
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("sa_bulk_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                item { OrgErrorCard(message = errorMessage, onRetryClicked = {}) }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.sa_shift_label), style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeShifts.forEach { sh ->
                                FilterChip(selected = selectedShiftId == sh.id, onClick = { selectedShiftId = sh.id }, label = { Text(sh.shiftCode) })
                            }
                        }
                        Text(stringResource(R.string.emp_department_label), style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = selectedDeptId == null, onClick = { selectedDeptId = null }, label = { Text(stringResource(R.string.emp_all_departments)) })
                            departments.forEach { d ->
                                FilterChip(selected = selectedDeptId == d.id, onClick = { selectedDeptId = d.id }, label = { Text(d.name) })
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShiftAssignmentType.entries.forEach { t ->
                                FilterChip(
                                    selected = type == t,
                                    onClick = {
                                        type = t
                                        endDate = ShiftAssignmentPolicy.resolveEndDateForType(startDate, t, "")
                                    },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = startDate, onValueChange = { startDate = it }, label = { Text(stringResource(R.string.sa_start_date_label)) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = endDate, onValueChange = { endDate = it }, label = { Text(stringResource(R.string.sa_end_date_label)) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(stringResource(R.string.sa_notes_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader(title = stringResource(R.string.sa_select_employees_title, selectedEmpIds.size))
                    TextButton(
                        onClick = {
                            selectedEmpIds.clear()
                            selectedEmpIds.addAll(deptFilteredEmployees.map { it.id })
                        },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(stringResource(R.string.sa_select_all))
                    }
                }
            }

            items(deptFilteredEmployees, key = { it.id }) { emp ->
                val checked = selectedEmpIds.contains(emp.id)
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { c -> if (c) selectedEmpIds.add(emp.id) else selectedEmpIds.remove(emp.id) },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(emp.fullName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(emp.employeeCode, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { onSubmit(selectedEmpIds.toList(), selectedShiftId, startDate, endDate, type, notes) },
                    enabled = !saving && selectedEmpIds.isNotEmpty() && selectedShiftId.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sa_bulk_submit_button"),
                ) {
                    Icon(Icons.Outlined.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (saving) stringResource(R.string.shift_saving) else stringResource(R.string.sa_bulk_submit_action))
                }
            }

            if (bulkResult != null) {
                item { SectionHeader(title = stringResource(R.string.sa_bulk_results_title, bulkResult.successCount, bulkResult.failureCount)) }
                items(bulkResult.items, key = { it.employeeId }) { res ->
                    FoundationCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${res.employeeName} (${res.employeeCode})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(res.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPillCustom(
                                label = if (res.success) "OK" else "FAIL",
                                containerColor = if (res.success) StatusVerifiedBg else StatusErrorBg,
                                contentColor = if (res.success) StatusVerifiedFg else StatusErrorFg,
                            )
                        }
                    }
                }
            }
        }
    }
}
