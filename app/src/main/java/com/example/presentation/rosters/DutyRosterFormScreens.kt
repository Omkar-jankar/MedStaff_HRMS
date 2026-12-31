package com.example.presentation.rosters

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.domain.usecase.DutyRosterPolicy
import com.example.models.BulkDutyExecutionResult
import com.example.models.BulkDutyPreviewItem
import com.example.models.ConflictReviewDecision
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DutyEntryFormInput
import com.example.models.DutyPublishValidationSummary
import com.example.models.DutyRoster
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterFormInput
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DutyRosterFormScreen(
    editing: DutyRoster?,
    departments: List<Department>,
    defaultMonth: Int,
    defaultYear: Int,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (DutyRosterFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var selectedDeptId by remember(editing) { mutableStateOf(editing?.departmentId) }
    var month by remember(editing) { mutableIntStateOf(editing?.rosterMonth ?: defaultMonth) }
    var year by remember(editing) { mutableIntStateOf(editing?.rosterYear ?: defaultYear) }
    var notes by remember(editing) { mutableStateOf(editing?.notes.orEmpty()) }
    var reason by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "Create Duty Roster" else "Edit Draft Roster") },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    item { ErrorBanner(errorMessage) }
                }
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Roster Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dr_form_name"),
                    )
                }
                if (editing == null) {
                    item {
                        Text("Department Scope", style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = selectedDeptId == null, onClick = { selectedDeptId = null }, label = { Text("All Departments") })
                            departments.forEach { d ->
                                FilterChip(selected = selectedDeptId == d.id, onClick = { selectedDeptId = d.id }, label = { Text(d.name) })
                            }
                        }
                    }
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = month.toString(),
                                onValueChange = { it.toIntOrNull()?.let { m -> if (m in 1..12) month = m } },
                                label = { Text("Month (1-12)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = year.toString(),
                                onValueChange = { it.toIntOrNull()?.let { y -> year = y } },
                                label = { Text("Year") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                }
                if (editing != null) {
                    item {
                        OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Update Reason") }, modifier = Modifier.fillMaxWidth())
                    }
                }
                item {
                    Button(
                        enabled = !saving && name.trim().length >= 3,
                        onClick = { onSubmit(DutyRosterFormInput(name, selectedDeptId, month, year, notes, reason)) },
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dr_form_save_btn"),
                    ) { Text(if (saving) "Saving..." else "Save Draft Roster") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleDutyEntryScreen(
    roster: DutyRoster,
    preselectedDateIso: String?,
    employees: List<Employee>,
    departments: List<Department>,
    designations: List<Designation>,
    activeShifts: List<ShiftDefinition>,
    existingAssignments: List<ShiftAssignment>,
    holidays: List<HolidayRecord>,
    policies: List<WeeklyOffPolicy>,
    rotations: List<RotationPattern>,
    exceptions: List<WeeklyOffException>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (DutyEntryFormInput, String?) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    val deptScopedEmployees = remember(employees, roster.departmentId) {
        if (roster.departmentId.isNullOrBlank()) employees else employees.filter { it.departmentId == roster.departmentId }
    }
    var empId by remember { mutableStateOf(deptScopedEmployees.firstOrNull()?.id.orEmpty()) }
    var shiftId by remember { mutableStateOf(activeShifts.firstOrNull()?.id.orEmpty()) }
    var dateIso by remember { mutableStateOf(preselectedDateIso ?: "%04d-%02d-01".format(roster.rosterYear, roster.rosterMonth)) }
    var notes by remember { mutableStateOf("") }
    var confirmException by remember { mutableStateOf(false) }
    var exceptionReason by remember { mutableStateOf("") }
    var revisionReason by remember { mutableStateOf("") }

    val selectedEmp = deptScopedEmployees.firstOrNull { it.id == empId }
    val conflict = remember(selectedEmp, dateIso, holidays, policies, rotations, exceptions) {
        if (selectedEmp != null && DutyRosterPolicy.isDateInRosterPeriod(dateIso, roster.rosterYear, roster.rosterMonth)) {
            DutyRosterPolicy.evaluateCalendarConflict(selectedEmp.id, selectedEmp.departmentId, dateIso, holidays, policies, rotations, exceptions)
        } else null
    }
    val selectedShift = activeShifts.firstOrNull { it.id == shiftId }
    val candidateError = remember(selectedEmp, selectedShift, dateIso, existingAssignments) {
        DutyRosterPolicy.validateSingleCandidate(roster.hospitalId, roster, selectedEmp, selectedShift, dateIso, existingAssignments)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Schedule Duty · ${roster.name}") },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) item { ErrorBanner(errorMessage) }
                if (!candidateError.isNullOrBlank()) item { ErrorBanner(candidateError) }
                item {
                    OutlinedTextField(
                        value = dateIso,
                        onValueChange = { dateIso = it },
                        label = { Text("Duty Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dr_entry_date"),
                    )
                }
                item {
                    Text("Active Employee (Leave: NOT_VERIFIED)", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        deptScopedEmployees.forEach { e ->
                            FilterChip(selected = empId == e.id, onClick = { empId = e.id }, label = { Text("${e.fullName} (${e.employeeCode})") })
                        }
                    }
                }
                item {
                    Text("Active Shift (Phase 11)", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeShifts.forEach { s ->
                            FilterChip(selected = shiftId == s.id, onClick = { shiftId = s.id }, label = { Text("${s.shiftCode} (${s.startTimeLocal}-${s.endTimeLocal})") })
                        }
                    }
                }
                if (conflict != null && conflict.hasConflict) {
                    item {
                        Surface(color = StatusWarningBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().testTag("dr_entry_conflict_warning")) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarningFg)
                                    Text("${conflict.type.label}: ${conflict.details.orEmpty()}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = StatusWarningFg)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = confirmException, onCheckedChange = { confirmException = it })
                                    Text("Confirm scheduling exception", style = MaterialTheme.typography.bodySmall)
                                }
                                if (confirmException) {
                                    OutlinedTextField(
                                        value = exceptionReason,
                                        onValueChange = { exceptionReason = it },
                                        label = { Text("Exception reason (3+ chars)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
                if (roster.isPublished()) {
                    item {
                        OutlinedTextField(
                            value = revisionReason,
                            onValueChange = { revisionReason = it },
                            label = { Text("Revision reason (required for published roster)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item {
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                }
                item {
                    val canSubmit = !saving && candidateError == null &&
                        (!confirmException || exceptionReason.trim().length >= 3) &&
                        (!roster.isPublished() || revisionReason.trim().length >= 3)
                    Button(
                        enabled = canSubmit,
                        onClick = {
                            onSubmit(
                                DutyEntryFormInput(empId, shiftId, dateIso.trim(), notes, confirmException, exceptionReason),
                                revisionReason.takeIf { roster.isPublished() },
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dr_entry_submit_btn"),
                    ) { Text(if (saving) "Scheduling..." else "Assign Duty (via Phase 12)") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkDutyScheduleScreen(
    roster: DutyRoster,
    employees: List<Employee>,
    departments: List<Department>,
    activeShifts: List<ShiftDefinition>,
    previewItems: List<BulkDutyPreviewItem>,
    executionResult: BulkDutyExecutionResult?,
    saving: Boolean,
    errorMessage: String?,
    onPreview: (Set<String>, String, String, String, Set<WeekdayOption>) -> Unit,
    onExecute: (Set<String>, String, String, String, Set<WeekdayOption>, Boolean, String) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var deptFilter by remember { mutableStateOf(roster.departmentId) }
    val pool = remember(employees, deptFilter) {
        if (deptFilter.isNullOrBlank()) employees else employees.filter { it.departmentId == deptFilter }
    }
    var selectedEmps by remember { mutableStateOf<Set<String>>(emptySet()) }
    var shiftId by remember { mutableStateOf(activeShifts.firstOrNull()?.id.orEmpty()) }
    var startIso by remember { mutableStateOf("%04d-%02d-01".format(roster.rosterYear, roster.rosterMonth)) }
    var endIso by remember { mutableStateOf("%04d-%02d-07".format(roster.rosterYear, roster.rosterMonth)) }
    var weekdays by remember { mutableStateOf<Set<WeekdayOption>>(emptySet()) }
    var confirmExceptions by remember { mutableStateOf(false) }
    var exceptionReason by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bulk Duty Scheduling") },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 700.dp).testTag("dr_bulk_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) item { ErrorBanner(errorMessage) }
                item {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = deptFilter == null, onClick = { deptFilter = null }, label = { Text("All Depts") })
                        departments.forEach { d ->
                            FilterChip(selected = deptFilter == d.id, onClick = { deptFilter = d.id }, label = { Text(d.name) })
                        }
                    }
                }
                item {
                    Text("Select Employees (${selectedEmps.size})", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pool.forEach { e ->
                            FilterChip(
                                selected = e.id in selectedEmps,
                                onClick = { selectedEmps = if (e.id in selectedEmps) selectedEmps - e.id else selectedEmps + e.id },
                                label = { Text("${e.fullName} (${e.employeeCode})") },
                            )
                        }
                    }
                }
                item {
                    Text("Active Shift", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeShifts.forEach { s ->
                            FilterChip(selected = shiftId == s.id, onClick = { shiftId = s.id }, label = { Text(s.shiftCode) })
                        }
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(value = startIso, onValueChange = { startIso = it }, label = { Text("Start Date") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endIso, onValueChange = { endIso = it }, label = { Text("End Date") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Text("Recurring Weekdays (optional, empty = every day)", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeekdayOption.entries.forEach { wd ->
                            FilterChip(
                                selected = wd in weekdays,
                                onClick = { weekdays = if (wd in weekdays) weekdays - wd else weekdays + wd },
                                label = { Text(wd.shortLabel) },
                            )
                        }
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onPreview(selectedEmps, shiftId, startIso, endIso, weekdays) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("dr_bulk_preview_btn"),
                        ) { Text("Preview") }
                        Button(
                            enabled = !saving && previewItems.any { it.valid } && (!confirmExceptions || exceptionReason.trim().length >= 3),
                            onClick = { onExecute(selectedEmps, shiftId, startIso, endIso, weekdays, confirmExceptions, exceptionReason) },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("dr_bulk_execute_btn"),
                        ) { Text(if (saving) "Running..." else "Schedule") }
                    }
                }
                if (previewItems.any { it.conflictType != com.example.models.DutyConflictType.NONE }) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = confirmExceptions, onCheckedChange = { confirmExceptions = it })
                                Text("Confirm holiday/weekly-off exceptions", style = MaterialTheme.typography.bodySmall)
                            }
                            if (confirmExceptions) {
                                OutlinedTextField(value = exceptionReason, onValueChange = { exceptionReason = it }, label = { Text("Exception Reason") }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                if (executionResult != null) {
                    item {
                        FoundationCard(modifier = Modifier.fillMaxWidth().testTag("dr_bulk_result_card")) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Execution Report: ${executionResult.successCount} succeeded, ${executionResult.failureCount} failed", fontWeight = FontWeight.SemiBold)
                                executionResult.items.forEach { it ->
                                    Text("${if (it.success) "✓" else "✗"} ${it.employeeCode} ${it.dutyDateIso}: ${it.message}", style = MaterialTheme.typography.labelSmall, color = if (it.success) StatusVerifiedFg else StatusErrorFg)
                                }
                            }
                        }
                    }
                } else if (previewItems.isNotEmpty()) {
                    items(previewItems, key = { "${it.employeeId}_${it.dutyDateIso}" }) { item ->
                        Surface(
                            color = if (item.valid) StatusVerifiedBg.copy(alpha = 0.4f) else StatusErrorBg.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${item.employeeName} (${item.employeeCode}) · ${item.dutyDateIso}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                if (!item.valid) {
                                    Text("Blocked: ${item.errorReason}", style = MaterialTheme.typography.labelSmall, color = StatusErrorFg)
                                } else if (item.conflictType != com.example.models.DutyConflictType.NONE) {
                                    Text("Warning: ${item.conflictType.label} — ${item.conflictDetails.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                                } else {
                                    Text("Ready (Leave: ${item.leaveAvailability})", style = MaterialTheme.typography.labelSmall, color = StatusVerifiedFg)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DutyConflictReviewScreen(
    roster: DutyRoster,
    entries: List<DutyRosterEntry>,
    saving: Boolean,
    onDecision: (DutyRosterEntry, ConflictReviewDecision, String) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Conflict Review · ${roster.name}") },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("dr_conflict_review_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(entries, key = { it.id }) { e ->
                var reason by remember(e.id) { mutableStateOf(e.conflictReviewReason.orEmpty()) }
                FoundationCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${e.employeeName} · ${e.dutyDateIso}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(e.parsedReviewDecision().label, StatusWarningBg, StatusWarningFg)
                        }
                        Text("${e.parsedConflictType().label}: ${e.conflictDetails.orEmpty()}", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reviewer Reason (3+ chars)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !saving && reason.trim().length >= 3,
                                onClick = { onDecision(e, ConflictReviewDecision.APPROVED_EXCEPTION, reason) },
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text("Approve") }
                            OutlinedButton(
                                enabled = !saving && reason.trim().length >= 3,
                                onClick = { onDecision(e, ConflictReviewDecision.REJECTED, reason) },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text("Reject", color = StatusErrorFg) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublishRosterPreviewScreen(
    roster: DutyRoster,
    entries: List<DutyRosterEntry>,
    readiness: DutyPublishValidationSummary,
    saving: Boolean,
    errorMessage: String?,
    onConfirmPublish: () -> Unit,
    onOpenConflicts: () -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Publish Confirmation") },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp).testTag("dr_publish_preview"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) item { ErrorBanner(errorMessage) }
                item {
                    FoundationCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(roster.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                            Text("${DutyRosterPolicy.monthDisplayName(roster.rosterMonth)} ${roster.rosterYear} · ${roster.departmentName} · Rev ${roster.revision}", style = MaterialTheme.typography.bodySmall)
                            Text("Active Duties: ${readiness.activeEntries} · Staff Affected: ${readiness.affectedEmployeeCount}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelMedium)
                            Text("Pending Conflicts: ${readiness.pendingConflicts} · Approved Exceptions: ${readiness.approvedExceptions}", style = MaterialTheme.typography.labelSmall)
                            Text("Missing Phase 12 References: ${readiness.missingAssignmentRefs}", style = MaterialTheme.typography.labelSmall)
                            if (!readiness.blockingReason.isNullOrBlank()) {
                                Text(readiness.blockingReason, style = MaterialTheme.typography.bodySmall, color = StatusErrorFg, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (readiness.pendingConflicts > 0) {
                    item {
                        OutlinedButton(onClick = onOpenConflicts, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text("Review Pending Conflicts")
                        }
                    }
                }
                item {
                    Button(
                        enabled = !saving && readiness.canPublish,
                        onClick = onConfirmPublish,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("dr_confirm_publish_btn"),
                    ) { Text(if (saving) "Publishing..." else "Confirm & Publish Roster") }
                }
                items(entries.filter { it.isScheduled() }.take(30), key = { it.id }) { e ->
                    Text("${e.dutyDateIso} · ${e.employeeCode} · ${e.shiftCode} (${DutyRosterPolicy.dutyTimeWindowLabel(e)})", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(color = StatusErrorBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text(message, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
    }
}
