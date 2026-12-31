package com.example.presentation.calendar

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Switch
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
import com.example.models.CalendarScopeType
import com.example.models.Department
import com.example.models.Employee
import com.example.models.HolidayFormInput
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.RotationCycleType
import com.example.models.RotationPattern
import com.example.models.RotationPatternFormInput
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffExceptionFormInput
import com.example.models.WeeklyOffPolicy
import com.example.models.WeeklyOffPolicyFormInput
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HolidayFormScreen(
    editing: HolidayRecord?,
    todayIso: String,
    departments: List<Department>,
    employees: List<Employee>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (HolidayFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var dateIso by remember(editing) { mutableStateOf(editing?.dateIso ?: todayIso) }
    var type by remember(editing) { mutableStateOf(editing?.parsedType() ?: HolidayType.CUSTOM) }
    var description by remember(editing) { mutableStateOf(editing?.description.orEmpty()) }
    var scope by remember(editing) { mutableStateOf(editing?.parsedScope() ?: CalendarScopeType.HOSPITAL) }
    var selectedDepts by remember(editing) { mutableStateOf(editing?.applicableDepartmentIds.orEmpty().toSet()) }
    var selectedEmps by remember(editing) { mutableStateOf(editing?.applicableEmployeeIds.orEmpty().toSet()) }
    var paid by remember(editing) { mutableStateOf(editing?.paid ?: true) }
    var recurring by remember(editing) { mutableStateOf(editing?.recurringYearly ?: false) }
    var reason by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "Add Holiday" else "Edit Holiday") },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp).testTag("cal_holiday_form_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    item { Text(errorMessage, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall) }
                }
                item {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Holiday Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("cal_holiday_name_input"))
                }
                item {
                    OutlinedTextField(value = dateIso, onValueChange = { dateIso = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("cal_holiday_date_input"))
                }
                item {
                    Text("Holiday Type (classification only)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HolidayType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) })
                        }
                    }
                }
                item {
                    Text("Applicability Scope", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalendarScopeType.entries.forEach { s ->
                            FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(s.label) })
                        }
                    }
                }
                if (scope == CalendarScopeType.DEPARTMENT) {
                    item {
                        FoundationCard {
                            Column(modifier = Modifier.padding(12.dp)) {
                                departments.forEach { d ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = d.id in selectedDepts,
                                            onCheckedChange = { c -> selectedDepts = if (c) selectedDepts + d.id else selectedDepts - d.id },
                                        )
                                        Text(d.name)
                                    }
                                }
                            }
                        }
                    }
                }
                if (scope == CalendarScopeType.EMPLOYEE) {
                    item {
                        FoundationCard {
                            Column(modifier = Modifier.padding(12.dp)) {
                                employees.forEach { e ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = e.id in selectedEmps,
                                            onCheckedChange = { c -> selectedEmps = if (c) selectedEmps + e.id else selectedEmps - e.id },
                                        )
                                        Text("${e.fullName} (${e.employeeCode})")
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Paid Holiday")
                        Switch(checked = paid, onCheckedChange = { paid = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Recurring Yearly")
                        Switch(checked = recurring, onCheckedChange = { recurring = it })
                    }
                }
                if (editing != null) {
                    item {
                        OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Change Reason (optional)") }, modifier = Modifier.fillMaxWidth())
                    }
                }
                item {
                    Button(
                        onClick = {
                            onSubmit(
                                HolidayFormInput(
                                    name = name,
                                    dateIso = dateIso,
                                    holidayType = type,
                                    description = description,
                                    scopeType = scope,
                                    applicableDepartmentIds = selectedDepts.toList(),
                                    applicableEmployeeIds = selectedEmps.toList(),
                                    paid = paid,
                                    recurringYearly = recurring,
                                    reason = reason,
                                ),
                            )
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_save_holiday_button"),
                    ) {
                        Text(if (saving) "Saving…" else "Save Holiday")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyOffPolicyFormScreen(
    editing: WeeklyOffPolicy?,
    todayIso: String,
    departments: List<Department>,
    employees: List<Employee>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (WeeklyOffPolicyFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var scope by remember(editing) { mutableStateOf(editing?.parsedScope() ?: CalendarScopeType.HOSPITAL) }
    var deptId by remember(editing) { mutableStateOf(editing?.departmentId) }
    var empId by remember(editing) { mutableStateOf(editing?.employeeId) }
    var selectedDays by remember(editing) { mutableStateOf(editing?.parsedDays().orEmpty().toSet()) }
    var fromIso by remember(editing) { mutableStateOf(editing?.effectiveFromIso ?: todayIso) }
    var toIso by remember(editing) { mutableStateOf(editing?.effectiveToIso.orEmpty()) }
    var notes by remember(editing) { mutableStateOf(editing?.notes.orEmpty()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "New Weekly Off Policy" else "Edit Weekly Off Policy") },
                navigationIcon = { IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) } },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp).testTag("cal_policy_form_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    item { Text(errorMessage, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall) }
                }
                item { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Policy Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Text("Select Weekly-Off Day(s) — no default assumed", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeekdayOption.entries.forEach { d ->
                            FilterChip(
                                selected = d in selectedDays,
                                onClick = { selectedDays = if (d in selectedDays) selectedDays - d else selectedDays + d },
                                label = { Text(d.shortLabel) },
                                modifier = Modifier.testTag("cal_day_chip_${d.name}"),
                            )
                        }
                    }
                }
                if (editing == null) {
                    item {
                        Text("Scope", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CalendarScopeType.entries.forEach { s ->
                                FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(s.label) })
                            }
                        }
                    }
                    if (scope == CalendarScopeType.DEPARTMENT) {
                        item {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                departments.forEach { d ->
                                    FilterChip(selected = deptId == d.id, onClick = { deptId = d.id }, label = { Text(d.name) })
                                }
                            }
                        }
                    }
                    if (scope == CalendarScopeType.EMPLOYEE) {
                        item {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                employees.forEach { e ->
                                    FilterChip(selected = empId == e.id, onClick = { empId = e.id }, label = { Text("${e.fullName} (${e.employeeCode})") })
                                }
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = fromIso, onValueChange = { fromIso = it }, label = { Text("Effective From") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = toIso, onValueChange = { toIso = it }, label = { Text("Effective To (opt.)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item { OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth()) }
                item {
                    Button(
                        onClick = {
                            onSubmit(WeeklyOffPolicyFormInput(name, scope, deptId, empId, selectedDays.toList(), fromIso, toIso, notes))
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_save_policy_button"),
                    ) { Text(if (saving) "Saving…" else "Save Weekly-Off Policy") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RotationPatternFormScreen(
    editing: RotationPattern?,
    todayIso: String,
    departments: List<Department>,
    employees: List<Employee>,
    saving: Boolean,
    errorMessage: String?,
    onSubmit: (RotationPatternFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var cycle by remember(editing) { mutableStateOf(editing?.parsedCycle() ?: RotationCycleType.EVERY_TWO_WEEKS) }
    var customDays by remember(editing) { mutableIntStateOf(editing?.customCycleDays ?: 7) }
    var slots by remember(editing) {
        mutableStateOf(
            editing?.parsedSlots()?.takeIf { it.isNotEmpty() } ?: listOf(emptyList(), emptyList()),
        )
    }
    var scope by remember(editing) { mutableStateOf(editing?.parsedScope() ?: CalendarScopeType.DEPARTMENT) }
    var selectedDepts by remember(editing) { mutableStateOf(editing?.applicableDepartmentIds.orEmpty().toSet()) }
    var selectedEmps by remember(editing) { mutableStateOf(editing?.applicableEmployeeIds.orEmpty().toSet()) }
    var fromIso by remember(editing) { mutableStateOf(editing?.effectiveFromIso ?: todayIso) }
    var toIso by remember(editing) { mutableStateOf(editing?.effectiveToIso.orEmpty()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing == null) "New Rotation Pattern" else "Edit Rotation Pattern") },
                navigationIcon = { IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) } },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp).testTag("cal_rotation_form_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    item { Text(errorMessage, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall) }
                }
                item { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Rotation Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Text("Rotation Cycle", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RotationCycleType.entries.forEach { c ->
                            FilterChip(selected = cycle == c, onClick = { cycle = c }, label = { Text(c.label) })
                        }
                    }
                    if (cycle == RotationCycleType.CUSTOM) {
                        OutlinedTextField(
                            value = customDays.toString(),
                            onValueChange = { customDays = it.filter(Char::isDigit).toIntOrNull() ?: 7 },
                            label = { Text("Cycle Step (Days, 1–90)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item {
                    Text("Off Days Per Rotation Slot", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        slots.forEachIndexed { idx, slotDays ->
                            FoundationCard {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Slot ${idx + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        WeekdayOption.entries.forEach { d ->
                                            FilterChip(
                                                selected = d in slotDays,
                                                onClick = {
                                                    val next = if (d in slotDays) slotDays - d else slotDays + d
                                                    slots = slots.toMutableList().also { it[idx] = next }
                                                },
                                                label = { Text(d.shortLabel) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { if (slots.size < 12) slots = slots + listOf(emptyList()) }) { Text("Add Slot") }
                            if (slots.size > 1) {
                                OutlinedButton(onClick = { slots = slots.dropLast(1) }) { Text("Remove Last") }
                            }
                        }
                    }
                }
                if (editing == null) {
                    item {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CalendarScopeType.entries.forEach { s ->
                                FilterChip(selected = scope == s, onClick = { scope = s }, label = { Text(s.label) })
                            }
                        }
                        if (scope == CalendarScopeType.DEPARTMENT) {
                            departments.forEach { d ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = d.id in selectedDepts, onCheckedChange = { c -> selectedDepts = if (c) selectedDepts + d.id else selectedDepts - d.id })
                                    Text(d.name)
                                }
                            }
                        }
                        if (scope == CalendarScopeType.EMPLOYEE) {
                            employees.forEach { e ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = e.id in selectedEmps, onCheckedChange = { c -> selectedEmps = if (c) selectedEmps + e.id else selectedEmps - e.id })
                                    Text("${e.fullName} (${e.employeeCode})")
                                }
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = fromIso, onValueChange = { fromIso = it }, label = { Text("Effective From") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = toIso, onValueChange = { toIso = it }, label = { Text("Effective To (opt.)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Button(
                        onClick = {
                            onSubmit(
                                RotationPatternFormInput(
                                    name = name,
                                    cycleType = cycle,
                                    customCycleDays = customDays,
                                    slotOffDays = slots,
                                    scopeType = scope,
                                    applicableDepartmentIds = selectedDepts.toList(),
                                    applicableEmployeeIds = selectedEmps.toList(),
                                    effectiveFromIso = fromIso,
                                    effectiveToIso = toIso,
                                ),
                            )
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_save_rotation_button"),
                    ) { Text(if (saving) "Saving…" else "Save Rotation Pattern") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyOffExceptionFormScreen(
    todayIso: String,
    employees: List<Employee>,
    saving: Boolean,
    errorMessage: String?,
    resolveOriginalOff: (Employee, String) -> List<WeekdayOption>,
    onSubmit: (WeeklyOffExceptionFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    var selectedEmp by remember { mutableStateOf(employees.firstOrNull()) }
    var effectiveDate by remember { mutableStateOf(todayIso) }
    var revisedDays by remember { mutableStateOf<Set<WeekdayOption>>(emptySet()) }
    var reason by remember { mutableStateOf("") }
    val origDays = remember(selectedEmp, effectiveDate) {
        selectedEmp?.let { resolveOriginalOff(it, effectiveDate) }.orEmpty()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Weekly-Off Exception") },
                navigationIcon = { IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) } },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 640.dp).testTag("cal_exception_form_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    item { Text(errorMessage, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall) }
                }
                item {
                    Text("Employee", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        employees.forEach { e ->
                            FilterChip(selected = selectedEmp?.id == e.id, onClick = { selectedEmp = e }, label = { Text("${e.fullName} (${e.employeeCode})") })
                        }
                    }
                }
                item { OutlinedTextField(value = effectiveDate, onValueChange = { effectiveDate = it }, label = { Text("Effective Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Text("Original Weekly Off: ${origDays.joinToString(", ") { it.label }.ifBlank { "None configured" }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text("Revised Weekly-Off Day(s)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeekdayOption.entries.forEach { d ->
                            FilterChip(
                                selected = d in revisedDays,
                                onClick = { revisedDays = if (d in revisedDays) revisedDays - d else revisedDays + d },
                                label = { Text(d.shortLabel) },
                            )
                        }
                    }
                }
                item { OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason (required)") }, modifier = Modifier.fillMaxWidth()) }
                item {
                    Button(
                        onClick = {
                            onSubmit(
                                WeeklyOffExceptionFormInput(
                                    employeeId = selectedEmp?.id.orEmpty(),
                                    originalWeeklyOffDays = origDays,
                                    revisedWeeklyOffDays = revisedDays.toList(),
                                    effectiveDateIso = effectiveDate,
                                    reason = reason,
                                ),
                            )
                        },
                        enabled = !saving && selectedEmp != null,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cal_save_exception_button"),
                    ) { Text(if (saving) "Saving…" else "Save Exception") }
                }
            }
        }
    }
}
