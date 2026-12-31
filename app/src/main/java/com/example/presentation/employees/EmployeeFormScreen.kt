package com.example.presentation.employees

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeGender
import com.example.models.EmployeeRehireInput
import com.example.models.EmploymentType
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgSelectionFieldGroup
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun EmployeeFormScreen(
    formState: EmployeeFormState,
    departments: List<Department>,
    designations: List<Designation>,
    onUpdateForm: ((EmployeeFormState) -> EmployeeFormState) -> Unit,
    onRegenerateEmployeeCode: () -> Unit,
    onSubmit: () -> Unit,
    onRehireCandidate: (Employee, EmployeeRehireInput) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val isEditing = !formState.editingId.isNullOrBlank()
    var rehireTarget by remember { mutableStateOf<Employee?>(null) }

    // Zero-permission Android Photo Picker (no storage permissions required)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onUpdateForm { it.copy(profilePhotoLocalUri = uri.toString(), submitError = null) }
        }
    }

    rehireTarget?.let { candidate ->
        EmployeeRehireDialog(
            employee = candidate,
            departments = departments,
            designations = designations,
            onDismiss = { rehireTarget = null },
            onConfirm = { input ->
                rehireTarget = null
                onRehireCandidate(candidate, input)
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("employee_form_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("emp_form_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.org_back),
                        )
                    }
                    Text(
                        text = stringResource(if (isEditing) R.string.emp_edit_title else R.string.emp_create_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (!isEditing) {
                item {
                    Surface(
                        color = StatusWarningBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emp_form_pending_backend_banner"),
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

            formState.duplicateMatch?.let { dup ->
                item {
                    Surface(
                        color = StatusErrorBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emp_duplicate_alert_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.emp_duplicate_detected_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = StatusErrorFg,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = dup.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusErrorFg,
                            )
                            dup.rehireCandidate?.let { candidate ->
                                Button(
                                    onClick = { rehireTarget = candidate },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("emp_rehire_candidate_button"),
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.emp_rehire_existing_fmt, candidate.employeeCode))
                                }
                            }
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Auto-generated, read-only Employee ID
                        OutlinedTextField(
                            value = formState.employeeCode,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.emp_id_label)) },
                            supportingText = {
                                Text(
                                    stringResource(
                                        if (isEditing) R.string.emp_id_locked_hint else R.string.emp_id_auto_hint,
                                    ),
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                            trailingIcon = if (!isEditing) {
                                {
                                    IconButton(
                                        onClick = onRegenerateEmployeeCode,
                                        modifier = Modifier.testTag("emp_regen_id_button"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.Refresh,
                                            contentDescription = stringResource(R.string.emp_regen_id_cd),
                                        )
                                    }
                                }
                            } else null,
                            isError = formState.fieldErrors.containsKey("code"),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_code_input"),
                        )

                        OutlinedTextField(
                            value = formState.fullName,
                            onValueChange = { v ->
                                onUpdateForm { it.copy(fullName = v, fieldErrors = it.fieldErrors - "fullName", submitError = null) }
                            },
                            label = { Text(stringResource(R.string.emp_full_name_label)) },
                            isError = formState.fieldErrors.containsKey("fullName"),
                            supportingText = formState.fieldErrors["fullName"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_name_input"),
                        )

                        OutlinedTextField(
                            value = formState.mobile,
                            onValueChange = { v ->
                                onUpdateForm {
                                    it.copy(mobile = v, fieldErrors = it.fieldErrors - "mobile", duplicateMatch = null, submitError = null)
                                }
                            },
                            label = { Text(stringResource(R.string.emp_mobile_label)) },
                            placeholder = { Text(stringResource(R.string.emp_mobile_hint)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            isError = formState.fieldErrors.containsKey("mobile"),
                            supportingText = formState.fieldErrors["mobile"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_mobile_input"),
                        )

                        OutlinedTextField(
                            value = formState.email,
                            onValueChange = { v ->
                                onUpdateForm {
                                    it.copy(email = v, fieldErrors = it.fieldErrors - "email", duplicateMatch = null, submitError = null)
                                }
                            },
                            label = { Text(stringResource(R.string.emp_email_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            isError = formState.fieldErrors.containsKey("email"),
                            supportingText = formState.fieldErrors["email"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_email_input"),
                        )

                        OutlinedTextField(
                            value = formState.dateOfBirthIso,
                            onValueChange = { v ->
                                onUpdateForm { it.copy(dateOfBirthIso = v, fieldErrors = it.fieldErrors - "dob", submitError = null) }
                            },
                            label = { Text(stringResource(R.string.emp_dob_label)) },
                            placeholder = { Text("YYYY-MM-DD") },
                            isError = formState.fieldErrors.containsKey("dob"),
                            supportingText = formState.fieldErrors["dob"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_dob_input"),
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.emp_gender_label), style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EmployeeGender.entries.forEach { g ->
                                    FilterChip(
                                        selected = formState.gender == g.name,
                                        onClick = {
                                            onUpdateForm {
                                                it.copy(
                                                    gender = if (it.gender == g.name) "" else g.name,
                                                    fieldErrors = it.fieldErrors - "gender",
                                                )
                                            }
                                        },
                                        label = { Text(g.label) },
                                        modifier = Modifier.testTag("emp_gender_chip_${g.name.lowercase()}"),
                                    )
                                }
                            }
                            formState.fieldErrors["gender"]?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        OutlinedTextField(
                            value = formState.address,
                            onValueChange = { v ->
                                onUpdateForm { it.copy(address = v, fieldErrors = it.fieldErrors - "address", submitError = null) }
                            },
                            label = { Text(stringResource(R.string.emp_address_label)) },
                            isError = formState.fieldErrors.containsKey("address"),
                            supportingText = formState.fieldErrors["address"]?.let { { Text(it) } },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_address_input"),
                        )

                        // Phase 7 Active-only Department & dependent Designation selector
                        OrgSelectionFieldGroup(
                            departments = departments,
                            designations = designations,
                            selectedDepartmentId = formState.departmentId,
                            selectedDesignationId = formState.designationId,
                            onSelectionChanged = { dId, desigId ->
                                onUpdateForm {
                                    it.copy(
                                        departmentId = dId,
                                        designationId = desigId,
                                        fieldErrors = it.fieldErrors - "department" - "designation",
                                        submitError = null,
                                    )
                                }
                            },
                            departmentError = formState.fieldErrors["department"],
                            designationError = formState.fieldErrors["designation"],
                        )

                        OutlinedTextField(
                            value = formState.joiningDateIso,
                            onValueChange = { v ->
                                onUpdateForm { it.copy(joiningDateIso = v, fieldErrors = it.fieldErrors - "joiningDate", submitError = null) }
                            },
                            label = { Text(stringResource(R.string.emp_joining_date_label)) },
                            placeholder = { Text("YYYY-MM-DD") },
                            isError = formState.fieldErrors.containsKey("joiningDate"),
                            supportingText = formState.fieldErrors["joiningDate"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_joining_date_input"),
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.emp_type_label), style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EmploymentType.entries.forEach { t ->
                                    FilterChip(
                                        selected = formState.employmentType == t,
                                        onClick = { onUpdateForm { it.copy(employmentType = t) } },
                                        label = { Text(t.label) },
                                        modifier = Modifier.testTag("emp_type_chip_${t.name.lowercase()}"),
                                    )
                                }
                            }
                        }

                        // Zero-permission Photo Picker with honest PENDING_STORAGE indicator
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.emp_photo_label), style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("emp_pick_photo_button"),
                                ) {
                                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        stringResource(
                                            if (formState.profilePhotoLocalUri.isNullOrBlank()) R.string.emp_pick_photo_action
                                            else R.string.emp_change_photo_action,
                                        ),
                                    )
                                }
                                if (!formState.profilePhotoLocalUri.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onUpdateForm { it.copy(profilePhotoLocalUri = null) } },
                                        modifier = Modifier.testTag("emp_clear_photo_button"),
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.emp_remove_photo_cd),
                                        )
                                    }
                                }
                            }
                            if (!formState.profilePhotoLocalUri.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusPillCustom(
                                        label = stringResource(R.string.emp_photo_pending_storage),
                                        containerColor = StatusWarningBg,
                                        contentColor = StatusWarningFg,
                                    )
                                    Text(
                                        text = stringResource(R.string.emp_photo_pending_storage_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = formState.salaryStructureRef,
                            onValueChange = { v ->
                                onUpdateForm { it.copy(salaryStructureRef = v, fieldErrors = it.fieldErrors - "salaryRef", submitError = null) }
                            },
                            label = { Text(stringResource(R.string.emp_salary_ref_label)) },
                            placeholder = { Text(stringResource(R.string.emp_salary_ref_hint)) },
                            isError = formState.fieldErrors.containsKey("salaryRef"),
                            supportingText = {
                                Text(formState.fieldErrors["salaryRef"] ?: stringResource(R.string.emp_salary_ref_no_calc_note))
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("emp_form_salary_ref_input"),
                        )

                        if (!isEditing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.emp_initial_active_label), style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = formState.active,
                                    onCheckedChange = { checked -> onUpdateForm { it.copy(active = checked) } },
                                    modifier = Modifier.testTag("emp_form_active_switch"),
                                )
                            }
                        }

                        if (!formState.submitError.isNullOrBlank() && formState.duplicateMatch == null) {
                            Text(
                                text = formState.submitError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("emp_form_error"),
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
                                .testTag("emp_form_submit_button"),
                        ) {
                            if (formState.isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(if (isEditing) R.string.org_save_changes else R.string.emp_create_action))
                            }
                        }
                    }
                }
            }
        }
    }
}
