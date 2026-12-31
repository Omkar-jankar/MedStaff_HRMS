package com.example.presentation.shifts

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.ShiftPolicy
import com.example.models.BreakType
import com.example.models.Department
import com.example.models.HalfDayEvaluationPolicy
import com.example.models.LateMarkAction
import com.example.models.ShiftBreakEntry
import com.example.models.ShiftDayOfWeek
import com.example.models.ShiftDefinition
import com.example.models.ShiftFormInput
import com.example.models.ShiftType
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgErrorCard
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningFg

@Composable
fun ShiftFormScreen(
    editingShift: ShiftDefinition?,
    hospitalTimezone: String,
    activeDepartments: List<Department>,
    allDepartments: List<Department>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (ShiftFormInput) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    var name by remember(editingShift) { mutableStateOf(editingShift?.name.orEmpty()) }
    var shiftCode by remember(editingShift) { mutableStateOf(editingShift?.shiftCode.orEmpty()) }
    var description by remember(editingShift) { mutableStateOf(editingShift?.description.orEmpty()) }
    var selectedDeptId by remember(editingShift) { mutableStateOf(editingShift?.departmentId) }
    var shiftType by remember(editingShift) { mutableStateOf(editingShift?.parsedType() ?: ShiftType.CUSTOM) }
    var startTime by remember(editingShift) { mutableStateOf(editingShift?.startTimeLocal.orEmpty()) }
    var endTime by remember(editingShift) { mutableStateOf(editingShift?.endTimeLocal.orEmpty()) }
    var timezone by remember(editingShift) { mutableStateOf(editingShift?.hospitalTimezone?.ifBlank { hospitalTimezone } ?: hospitalTimezone) }
    var singleBreakText by remember(editingShift) { mutableStateOf(editingShift?.breakDurationMinutes?.toString() ?: "0") }

    val breaks = remember(editingShift) {
        mutableStateListOf<ShiftBreakEntry>().apply {
            editingShift?.breaks?.let { addAll(it) }
        }
    }

    var graceText by remember(editingShift) { mutableStateOf(editingShift?.gracePeriodMinutes?.toString() ?: "0") }
    var lateMarkAfterGrace by remember(editingShift) { mutableStateOf(editingShift?.lateMarkAfterGrace ?: true) }
    var lateThresholdText by remember(editingShift) { mutableStateOf(editingShift?.lateMarkThresholdMinutes?.toString() ?: "0") }
    var maxLateMarksText by remember(editingShift) { mutableStateOf(editingShift?.maxLateMarksPerPeriod?.toString() ?: "3") }
    var latePeriodDaysText by remember(editingShift) { mutableStateOf(editingShift?.lateMarkPeriodDays?.toString() ?: "30") }
    var lateMarkAction by remember(editingShift) { mutableStateOf(editingShift?.parsedLateMarkAction() ?: LateMarkAction.WARNING) }

    var halfDayHoursText by remember(editingShift) { mutableStateOf(editingShift?.halfDayWorkingHoursMinutes?.toString() ?: "0") }
    var halfDayThresholdText by remember(editingShift) { mutableStateOf(editingShift?.halfDayThresholdMinutes?.toString() ?: "0") }
    var minPresenceText by remember(editingShift) { mutableStateOf(editingShift?.minimumPresenceMinutes?.toString() ?: "0") }
    var halfDayPolicy by remember(editingShift) { mutableStateOf(editingShift?.parsedHalfDayPolicy() ?: HalfDayEvaluationPolicy.BELOW_HOURS) }

    var minWorkText by remember(editingShift) { mutableStateOf(editingShift?.minWorkingHoursMinutes?.takeIf { it > 0 }?.toString() ?: "420") }
    var maxWorkText by remember(editingShift) { mutableStateOf(editingShift?.maxWorkingHoursMinutes?.takeIf { it > 0 }?.toString() ?: "600") }
    var reason by remember(editingShift) { mutableStateOf("") }

    val selectedDays = remember(editingShift) {
        mutableStateListOf<ShiftDayOfWeek>().apply {
            val initial = editingShift?.weeklyWorkingDays
                ?.mapNotNull { ShiftDayOfWeek.fromRaw(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: listOf(
                    ShiftDayOfWeek.MON,
                    ShiftDayOfWeek.TUE,
                    ShiftDayOfWeek.WED,
                    ShiftDayOfWeek.THU,
                    ShiftDayOfWeek.FRI,
                    ShiftDayOfWeek.SAT,
                )
            addAll(initial)
        }
    }

    // Preserve currently assigned inactive department option on edit without offering other inactive ones.
    val deptOptions = remember(activeDepartments, allDepartments, editingShift) {
        val currentId = editingShift?.departmentId
        if (!currentId.isNullOrBlank() && activeDepartments.none { it.id == currentId }) {
            val existingInactive = allDepartments.firstOrNull { it.id == currentId }
            if (existingInactive != null) activeDepartments + existingInactive else activeDepartments
        } else activeDepartments
    }

    val liveTiming by remember(startTime, endTime, singleBreakText, timezone, breaks.toList()) {
        derivedStateOf {
            ShiftPolicy.calculateShiftTiming(
                startTimeLocal = startTime,
                endTimeLocal = endTime,
                breakDurationMinutes = singleBreakText.toIntOrNull() ?: 0,
                breaks = breaks.toList(),
                hospitalTimezone = timezone,
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ShiftTopBar(
            title = if (editingShift == null) stringResource(R.string.shift_create_title) else stringResource(R.string.shift_edit_title),
            subtitle = editingShift?.shiftCode,
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("shift_form_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                item { OrgErrorCard(message = errorMessage, onRetryClicked = {}) }
            }

            item { SectionHeader(title = stringResource(R.string.shift_basic_info_section)) }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(stringResource(R.string.shift_name_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("shift_name_input"),
                        )
                        OutlinedTextField(
                            value = shiftCode,
                            onValueChange = { shiftCode = it },
                            label = { Text(stringResource(R.string.shift_code_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("shift_code_input"),
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text(stringResource(R.string.shift_description_label)) },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth().testTag("shift_description_input"),
                        )
                        Text(stringResource(R.string.shift_type_label), style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ShiftType.entries.forEach { t ->
                                FilterChip(
                                    selected = shiftType == t,
                                    onClick = { shiftType = t },
                                    label = { Text(t.label) },
                                    modifier = Modifier.testTag("shift_type_${t.name}"),
                                )
                            }
                        }
                        Text(stringResource(R.string.shift_department_label), style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedDeptId.isNullOrBlank(),
                                onClick = { selectedDeptId = null },
                                label = { Text(stringResource(R.string.shift_general_label)) },
                                modifier = Modifier.testTag("shift_dept_general"),
                            )
                            deptOptions.forEach { dept ->
                                FilterChip(
                                    selected = selectedDeptId == dept.id,
                                    onClick = { selectedDeptId = dept.id },
                                    label = { Text(if (dept.active) dept.name else "${dept.name} (Inactive)") },
                                )
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.shift_timing_section)) }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = startTime,
                                onValueChange = { startTime = it },
                                label = { Text(stringResource(R.string.shift_start_time_label)) },
                                placeholder = { Text("09:00") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("shift_start_time_input"),
                            )
                            OutlinedTextField(
                                value = endTime,
                                onValueChange = { endTime = it },
                                label = { Text(stringResource(R.string.shift_end_time_label)) },
                                placeholder = { Text("17:00") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("shift_end_time_input"),
                            )
                        }
                        OutlinedTextField(
                            value = timezone,
                            onValueChange = { timezone = it },
                            label = { Text(stringResource(R.string.shift_timezone_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("shift_timezone_input"),
                        )

                        // Live timing preview
                        Surface(
                            color = if (liveTiming.isValid) StatusVerifiedBg else StatusErrorBg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("shift_live_preview_card"),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (liveTiming.isValid) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = stringResource(R.string.shift_live_preview_title),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = StatusVerifiedFg,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (liveTiming.overnight) {
                                            StatusPillCustom(
                                                label = stringResource(R.string.shift_overnight_badge),
                                                containerColor = MedicalTealContainer,
                                                contentColor = OnMedicalTealContainer,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Gross: ${ShiftPolicy.formatMinutesAsHours(liveTiming.grossDurationMinutes)} (${liveTiming.grossDurationMinutes}m) · Paid break: ${liveTiming.paidBreakMinutes}m · Unpaid break: ${liveTiming.unpaidBreakMinutes}m",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusVerifiedFg,
                                    )
                                    Text(
                                        text = "Net working: ${ShiftPolicy.formatMinutesAsHours(liveTiming.netWorkingMinutes)} (${liveTiming.netWorkingMinutes}m)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = StatusVerifiedFg,
                                    )
                                } else {
                                    Text(
                                        text = liveTiming.error ?: stringResource(R.string.shift_live_preview_invalid),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusErrorFg,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.shift_breaks_section)) }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (breaks.isEmpty()) {
                            OutlinedTextField(
                                value = singleBreakText,
                                onValueChange = { singleBreakText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_single_break_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("shift_single_break_input"),
                            )
                        } else {
                            breaks.forEachIndexed { idx, b ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedTextField(
                                                value = b.label,
                                                onValueChange = { breaks[idx] = b.copy(label = it) },
                                                label = { Text(stringResource(R.string.shift_break_label_hint)) },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(onClick = { breaks.removeAt(idx) }) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.shift_remove_break), tint = StatusErrorFg)
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = b.startTimeLocal,
                                                onValueChange = { breaks[idx] = b.copy(startTimeLocal = it) },
                                                label = { Text(stringResource(R.string.shift_break_start_optional)) },
                                                placeholder = { Text("13:00") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                            )
                                            OutlinedTextField(
                                                value = b.endTimeLocal,
                                                onValueChange = { breaks[idx] = b.copy(endTimeLocal = it) },
                                                label = { Text(stringResource(R.string.shift_break_end_optional)) },
                                                placeholder = { Text("13:30") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            OutlinedTextField(
                                                value = if (b.durationMinutes > 0) b.durationMinutes.toString() else "",
                                                onValueChange = {
                                                    breaks[idx] = b.copy(durationMinutes = it.filter(Char::isDigit).toIntOrNull() ?: 0)
                                                },
                                                label = { Text(stringResource(R.string.shift_break_minutes_label)) },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                            )
                                            BreakType.entries.forEach { bt ->
                                                FilterChip(
                                                    selected = b.parsedBreakType() == bt,
                                                    onClick = { breaks[idx] = b.copy(breakType = bt.name) },
                                                    label = { Text(bt.label) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { breaks.add(ShiftBreakEntry(label = "", durationMinutes = 15, breakType = BreakType.UNPAID.name)) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("shift_add_break_button"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.shift_add_break_action))
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.shift_attendance_rules_section)) }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = graceText,
                                onValueChange = { graceText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_grace_period_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("shift_grace_input"),
                            )
                            OutlinedTextField(
                                value = lateThresholdText,
                                onValueChange = { lateThresholdText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_late_threshold_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("shift_late_threshold_input"),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.shift_late_after_grace_label), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = lateMarkAfterGrace, onCheckedChange = { lateMarkAfterGrace = it })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = maxLateMarksText,
                                onValueChange = { maxLateMarksText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_max_late_input_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = latePeriodDaysText,
                                onValueChange = { latePeriodDaysText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_late_period_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(stringResource(R.string.shift_late_action_label), style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LateMarkAction.entries.forEach { act ->
                                FilterChip(
                                    selected = lateMarkAction == act,
                                    onClick = { lateMarkAction = act },
                                    label = { Text(act.label) },
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.shift_no_salary_deduction_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = halfDayHoursText,
                                onValueChange = { halfDayHoursText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_half_day_mins_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = halfDayThresholdText,
                                onValueChange = { halfDayThresholdText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_half_day_threshold_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = minPresenceText,
                            onValueChange = { minPresenceText = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.shift_min_presence_mins_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(R.string.shift_half_day_policy_label), style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HalfDayEvaluationPolicy.entries.forEach { p ->
                                FilterChip(
                                    selected = halfDayPolicy == p,
                                    onClick = { halfDayPolicy = p },
                                    label = { Text(p.label) },
                                )
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.shift_working_hours_days_section)) }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minWorkText,
                                onValueChange = { minWorkText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_min_work_mins_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("shift_min_work_input"),
                            )
                            OutlinedTextField(
                                value = maxWorkText,
                                onValueChange = { maxWorkText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.shift_max_work_mins_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("shift_max_work_input"),
                            )
                        }
                        Text(stringResource(R.string.shift_working_days_label), style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ShiftDayOfWeek.entries.forEach { day ->
                                val selected = selectedDays.contains(day)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (selected) selectedDays.remove(day) else selectedDays.add(day)
                                    },
                                    label = { Text(day.shortLabel) },
                                    modifier = Modifier.testTag("shift_day_${day.name}"),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text(stringResource(R.string.shift_reason_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("shift_reason_input"),
                        )
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        val selectedDept = deptOptions.firstOrNull { it.id == selectedDeptId }
                        onSubmit(
                            ShiftFormInput(
                                name = name,
                                shiftCode = shiftCode,
                                description = description,
                                departmentId = selectedDept?.id,
                                departmentName = selectedDept?.name,
                                shiftType = shiftType,
                                startTimeLocal = startTime,
                                endTimeLocal = endTime,
                                hospitalTimezone = timezone,
                                breakDurationMinutes = singleBreakText.toIntOrNull() ?: 0,
                                breaks = breaks.toList(),
                                gracePeriodMinutes = graceText.toIntOrNull() ?: 0,
                                lateMarkAfterGrace = lateMarkAfterGrace,
                                lateMarkThresholdMinutes = lateThresholdText.toIntOrNull() ?: 0,
                                maxLateMarksPerPeriod = maxLateMarksText.toIntOrNull() ?: 3,
                                lateMarkPeriodDays = latePeriodDaysText.toIntOrNull() ?: 30,
                                lateMarkAction = lateMarkAction,
                                halfDayWorkingHoursMinutes = halfDayHoursText.toIntOrNull() ?: 0,
                                halfDayThresholdMinutes = halfDayThresholdText.toIntOrNull() ?: 0,
                                minimumPresenceMinutes = minPresenceText.toIntOrNull() ?: 0,
                                halfDayEvaluationPolicy = halfDayPolicy,
                                minWorkingHoursMinutes = minWorkText.toIntOrNull() ?: 0,
                                maxWorkingHoursMinutes = maxWorkText.toIntOrNull() ?: 0,
                                weeklyWorkingDays = selectedDays.toList(),
                                reason = reason,
                            ),
                        )
                    },
                    enabled = !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("shift_save_button"),
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (saving) stringResource(R.string.shift_saving) else stringResource(R.string.shift_save_action))
                }
            }
        }
    }
}
