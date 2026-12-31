package com.example.presentation.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.models.AnnouncementAudience
import com.example.models.AnnouncementFormInput
import com.example.models.AnnouncementPriority
import com.example.models.AnnouncementValidationResult
import com.example.models.AnnouncementValidator
import com.example.models.Department
import com.example.models.Employee
import com.example.models.HospitalAnnouncement
import com.example.models.NotificationCenterCategory
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg

@Composable
fun AnnouncementEditorDialog(
    editing: HospitalAnnouncement?,
    departments: List<Department>,
    employees: List<Employee>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (AnnouncementFormInput) -> Unit,
) {
    var title by remember(editing) { mutableStateOf(editing?.title.orEmpty()) }
    var body by remember(editing) { mutableStateOf(editing?.body.orEmpty()) }
    var category by remember(editing) {
        mutableStateOf(
            if (editing != null) NotificationCenterCategory.fromRaw(editing.category)
            else NotificationCenterCategory.GENERAL_ANNOUNCEMENTS,
        )
    }
    var priority by remember(editing) {
        mutableStateOf(AnnouncementPriority.fromRaw(editing?.priority))
    }
    var audience by remember(editing) {
        mutableStateOf(AnnouncementAudience.fromRaw(editing?.targetAudience))
    }
    var selectedDeptId by remember(editing) { mutableStateOf(editing?.targetDepartmentId.orEmpty()) }
    var selectedDeptName by remember(editing) { mutableStateOf(editing?.targetDepartmentName.orEmpty()) }
    var selectedEmpIds by remember(editing) { mutableStateOf(editing?.targetEmployeeIds?.toSet().orEmpty()) }
    var expiryDateIso by remember(editing) { mutableStateOf(editing?.expiryDateIso.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun submit(publishNow: Boolean) {
        val selectedEmps = employees.filter { it.id in selectedEmpIds }
        val input = AnnouncementFormInput(
            editingId = editing?.id,
            title = title,
            body = body,
            category = category,
            priority = priority,
            audience = audience,
            targetDepartmentId = selectedDeptId.takeIf { it.isNotBlank() },
            targetDepartmentName = selectedDeptName.takeIf { it.isNotBlank() },
            targetEmployeeIds = selectedEmpIds.toList(),
            targetUserIds = selectedEmps.mapNotNull { it.userId.takeIf(String::isNotBlank) }.distinct(),
            expiryDateIso = expiryDateIso,
            publishNow = publishNow,
        )
        when (val res = AnnouncementValidator.validate(input)) {
            is AnnouncementValidationResult.Invalid -> validationError = res.message
            AnnouncementValidationResult.Valid -> {
                validationError = null
                onSubmit(input)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("ntf_editor_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(if (editing == null) R.string.ntf_create_title else R.string.ntf_edit_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )

                validationError?.let { err ->
                    Surface(
                        color = StatusErrorBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ntf_editor_error"),
                    ) {
                        Text(
                            text = err,
                            color = StatusErrorFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; validationError = null },
                    label = { Text(stringResource(R.string.ntf_field_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ntf_title_input"),
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it; validationError = null },
                    label = { Text(stringResource(R.string.ntf_field_body)) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("ntf_body_input"),
                )

                Text(stringResource(R.string.ntf_field_category), style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NotificationCenterCategory.assignableForAnnouncements()) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) },
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }

                Text(stringResource(R.string.ntf_field_priority), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AnnouncementPriority.entries.forEach { p ->
                        val pLabel = when (p) {
                            AnnouncementPriority.NORMAL -> stringResource(R.string.ntf_priority_normal)
                            AnnouncementPriority.IMPORTANT -> stringResource(R.string.ntf_priority_important)
                            AnnouncementPriority.URGENT -> stringResource(R.string.ntf_priority_urgent)
                        }
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(pLabel) },
                            modifier = Modifier.weight(1f).height(48.dp),
                        )
                    }
                }

                Text(stringResource(R.string.ntf_field_audience), style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AnnouncementAudience.entries) { aud ->
                        val aLabel = when (aud) {
                            AnnouncementAudience.ALL_EMPLOYEES -> stringResource(R.string.ntf_aud_all)
                            AnnouncementAudience.DEPARTMENT -> stringResource(R.string.ntf_aud_dept)
                            AnnouncementAudience.SELECTED_EMPLOYEES -> stringResource(R.string.ntf_aud_selected)
                            AnnouncementAudience.ADMIN_HR_ONLY -> stringResource(R.string.ntf_aud_admin_hr)
                        }
                        FilterChip(
                            selected = audience == aud,
                            onClick = { audience = aud; validationError = null },
                            label = { Text(aLabel) },
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }

                if (audience == AnnouncementAudience.DEPARTMENT) {
                    Text(stringResource(R.string.ntf_field_department), style = MaterialTheme.typography.labelLarge)
                    if (departments.isEmpty()) {
                        Text(
                            text = "No departments loaded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(departments, key = { it.id }) { dept ->
                                FilterChip(
                                    selected = selectedDeptId == dept.id,
                                    onClick = {
                                        selectedDeptId = dept.id
                                        selectedDeptName = dept.name
                                        validationError = null
                                    },
                                    label = { Text(dept.name) },
                                    modifier = Modifier.height(48.dp),
                                )
                            }
                        }
                    }
                }

                if (audience == AnnouncementAudience.SELECTED_EMPLOYEES) {
                    Text(
                        text = "${stringResource(R.string.ntf_field_employees)} (${selectedEmpIds.size})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (employees.isEmpty()) {
                            Text(
                                text = "No active employees loaded.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            employees.take(60).forEach { emp ->
                                val checked = emp.id in selectedEmpIds
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedEmpIds = if (checked) selectedEmpIds - emp.id else selectedEmpIds + emp.id
                                            validationError = null
                                        },
                                    )
                                    Text(
                                        text = "${emp.fullName} (${emp.employeeCode})",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = expiryDateIso,
                    onValueChange = { expiryDateIso = it; validationError = null },
                    label = { Text(stringResource(R.string.ntf_field_expiry)) },
                    placeholder = { Text("2026-12-31") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ntf_expiry_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { submit(publishNow = false) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("ntf_save_draft_btn"),
                    ) {
                        Text(stringResource(R.string.ntf_save_draft), maxLines = 1)
                    }
                    Button(
                        onClick = { submit(publishNow = true) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("ntf_publish_now_btn"),
                    ) {
                        Text(stringResource(R.string.ntf_publish_now), maxLines = 1)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.ess_cancel))
                    }
                }
            }
        }
    }
}
