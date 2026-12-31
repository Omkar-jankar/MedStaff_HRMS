package com.example.presentation.staffing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.Department
import com.example.models.Designation
import com.example.models.ReplacementCandidateEvaluation
import com.example.models.ReplacementRequestFormInput
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.StaffShortageAlert
import com.example.models.StaffingRequirement
import com.example.models.StaffingRequirementFormInput

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffingRequirementFormScreen(
    editing: StaffingRequirement?,
    departments: List<Department>,
    designations: List<Designation>,
    activeShifts: List<ShiftDefinition>,
    defaultDateIso: String,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (StaffingRequirementFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)

    var selectedDeptId by remember(editing) { mutableStateOf(editing?.departmentId ?: departments.firstOrNull()?.id.orEmpty()) }
    var selectedDesigId by remember(editing) { mutableStateOf(editing?.designationId) }
    var selectedShiftId by remember(editing) { mutableStateOf(editing?.shiftId ?: activeShifts.firstOrNull()?.id.orEmpty()) }
    var minStaff by remember(editing) { mutableStateOf((editing?.minimumRequiredStaff ?: 1).toString()) }
    var fromIso by remember(editing) { mutableStateOf(editing?.effectiveFromIso?.ifBlank { defaultDateIso } ?: defaultDateIso) }
    var toIso by remember(editing) { mutableStateOf(editing?.effectiveToIso?.ifBlank { defaultDateIso } ?: defaultDateIso) }
    var priority by remember(editing) { mutableStateOf((editing?.priority ?: 1).toString()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) stringResource(R.string.stf_add_requirement) else stringResource(R.string.stf_edit_requirement)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            errorMessage?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }

            Text(stringResource(R.string.stf_select_department), style = MaterialTheme.typography.labelLarge)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                departments.forEach { d ->
                    FilterChip(
                        selected = selectedDeptId == d.id,
                        onClick = { selectedDeptId = d.id },
                        label = { Text(d.name) },
                    )
                }
            }

            Text(stringResource(R.string.stf_select_designation_optional), style = MaterialTheme.typography.labelLarge)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedDesigId == null,
                    onClick = { selectedDesigId = null },
                    label = { Text(stringResource(R.string.stf_all_designations)) },
                )
                designations.forEach { dg ->
                    FilterChip(
                        selected = selectedDesigId == dg.id,
                        onClick = { selectedDesigId = dg.id },
                        label = { Text(dg.title) },
                    )
                }
            }

            Text(stringResource(R.string.stf_select_shift), style = MaterialTheme.typography.labelLarge)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                activeShifts.forEach { s ->
                    FilterChip(
                        selected = selectedShiftId == s.id,
                        onClick = { selectedShiftId = s.id },
                        label = { Text("${s.shiftCode} · ${s.name}") },
                    )
                }
            }

            OutlinedTextField(
                value = minStaff,
                onValueChange = { minStaff = it.filter(Char::isDigit) },
                label = { Text(stringResource(R.string.stf_min_required_staff)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("stf_req_min_staff_input"),
            )
            OutlinedTextField(
                value = fromIso,
                onValueChange = { fromIso = it.trim() },
                label = { Text(stringResource(R.string.stf_effective_from)) },
                modifier = Modifier.fillMaxWidth().testTag("stf_req_from_input"),
            )
            OutlinedTextField(
                value = toIso,
                onValueChange = { toIso = it.trim() },
                label = { Text(stringResource(R.string.stf_effective_to)) },
                modifier = Modifier.fillMaxWidth().testTag("stf_req_to_input"),
            )
            OutlinedTextField(
                value = priority,
                onValueChange = { priority = it.filter(Char::isDigit) },
                label = { Text(stringResource(R.string.stf_priority_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("stf_req_priority_input"),
            )

            Button(
                onClick = {
                    onSubmit(
                        StaffingRequirementFormInput(
                            departmentId = selectedDeptId,
                            designationId = selectedDesigId,
                            shiftId = selectedShiftId,
                            minimumRequiredStaff = minStaff.toIntOrNull() ?: 0,
                            effectiveFromIso = fromIso,
                            effectiveToIso = toIso,
                            priority = priority.toIntOrNull() ?: 1,
                        ),
                    )
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth().testTag("stf_req_save_button"),
            ) {
                Text(stringResource(R.string.stf_save_requirement))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplacementRequestFormScreen(
    alert: StaffShortageAlert?,
    assignments: List<ShiftAssignment>,
    shifts: List<ShiftDefinition>,
    evaluateCandidates: (ShiftAssignment, ShiftDefinition) -> List<ReplacementCandidateEvaluation>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (ReplacementRequestFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)

    val matchingAssignments = remember(assignments, alert) {
        val active = assignments.filter { it.isActive() }
        if (alert == null) active
        else active.filter { it.shiftId == alert.shiftId && it.startDateIso <= alert.dutyDateIso && it.endDateIso >= alert.dutyDateIso }
            .ifEmpty { active }
    }

    var selectedAssignmentId by remember(matchingAssignments) { mutableStateOf(matchingAssignments.firstOrNull()?.id.orEmpty()) }
    val selectedAssignment = matchingAssignments.firstOrNull { it.id == selectedAssignmentId }
    val selectedShift = selectedAssignment?.let { a -> shifts.firstOrNull { it.id == a.shiftId } }
    val candidates = remember(selectedAssignment, selectedShift) {
        if (selectedAssignment != null && selectedShift != null) evaluateCandidates(selectedAssignment, selectedShift) else emptyList()
    }
    var selectedCandidateId by remember(candidates) {
        mutableStateOf(candidates.firstOrNull { it.eligible }?.employee?.id.orEmpty())
    }
    var reason by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stf_new_replacement)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            errorMessage?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }

            alert?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("Shortage Context: ${it.departmentName} · ${it.shiftCode}", fontWeight = FontWeight.SemiBold)
                        Text("${it.dutyDateIso} · Assigned ${it.assignedStaff}/${it.requiredStaff} (Short ${it.shortageCount})")
                    }
                }
            }

            Text(stringResource(R.string.stf_select_assignment_to_replace), style = MaterialTheme.typography.labelLarge)
            if (matchingAssignments.isEmpty()) {
                Text(stringResource(R.string.stf_no_active_assignments), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                matchingAssignments.take(25).forEach { a ->
                    val selected = a.id == selectedAssignmentId
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedAssignmentId = a.id }
                            .testTag("stf_pick_asgn_${a.id}"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${a.employeeName} (${a.employeeCode})", fontWeight = FontWeight.SemiBold)
                            Text("${a.shiftCode} · ${a.startDateIso}..${a.endDateIso}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (candidates.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.stf_select_replacement_employee), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(R.string.stf_leave_not_verified),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                candidates.take(30).forEach { eval ->
                    val selected = eval.employee.id == selectedCandidateId
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = eval.eligible) { selectedCandidateId = eval.employee.id }
                            .testTag("stf_pick_cand_${eval.employee.id}"),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                !eval.eligible -> MaterialTheme.colorScheme.surfaceContainerLowest
                                selected -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "${eval.employee.fullName} (${eval.employee.employeeCode})",
                                fontWeight = FontWeight.SemiBold,
                                color = if (eval.eligible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = when {
                                    !eval.eligible -> "Blocked: ${eval.blockingReason}"
                                    eval.conflictWarning != null -> "Eligible with warning: ${eval.conflictWarning} · Leave: ${eval.leaveAvailability}"
                                    else -> "Available · Leave: ${eval.leaveAvailability}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    !eval.eligible || eval.conflictWarning != null -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(stringResource(R.string.stf_reason_required)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("stf_rpl_reason_input"),
            )

            Button(
                onClick = {
                    onSubmit(
                        ReplacementRequestFormInput(
                            shortageAlertId = alert?.id,
                            originalAssignmentId = selectedAssignmentId,
                            replacementEmployeeId = selectedCandidateId,
                            reason = reason,
                        ),
                    )
                },
                enabled = !saving && selectedAssignmentId.isNotBlank() && selectedCandidateId.isNotBlank() && reason.trim().length >= 3,
                modifier = Modifier.fillMaxWidth().testTag("stf_rpl_submit_button"),
            ) {
                Text(stringResource(R.string.stf_submit_replacement))
            }
        }
    }
}
