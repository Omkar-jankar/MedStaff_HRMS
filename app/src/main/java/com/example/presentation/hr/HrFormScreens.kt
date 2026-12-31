package com.example.presentation.hr

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.HrCredentialHandoff
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun CreateHrScreen(
    formState: HrCreateFormState,
    isBackendConfigured: Boolean,
    onUpdateForm: ((HrCreateFormState) -> HrCreateFormState) -> Unit,
    onRegenerateUserId: () -> Unit,
    onTogglePermission: (HrPermissionKey, Boolean) -> Unit,
    onSubmit: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("create_hr_screen"),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("create_hr_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hr_back))
                    }
                    Text(
                        text = stringResource(R.string.hr_create_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (!isBackendConfigured) {
                item {
                    FoundationCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusWarningFg)
                            Text(
                                text = stringResource(R.string.hr_backend_unconfigured_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = formState.hrUserId,
                                onValueChange = { value -> onUpdateForm { it.copy(hrUserId = value, userIdError = null) } },
                                label = { Text(stringResource(R.string.hr_field_user_id)) },
                                isError = formState.userIdError != null,
                                supportingText = formState.userIdError?.let { err -> { Text(err) } },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("create_hr_user_id_input"),
                            )
                            IconButton(
                                onClick = onRegenerateUserId,
                                modifier = Modifier.testTag("create_hr_regen_id_button"),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.hr_regen_id))
                            }
                        }

                        OutlinedTextField(
                            value = formState.fullName,
                            onValueChange = { v -> onUpdateForm { it.copy(fullName = v, fullNameError = null) } },
                            label = { Text(stringResource(R.string.hr_field_full_name)) },
                            isError = formState.fullNameError != null,
                            supportingText = formState.fullNameError?.let { err -> { Text(err) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_hr_name_input"),
                        )

                        OutlinedTextField(
                            value = formState.mobile,
                            onValueChange = { v -> onUpdateForm { it.copy(mobile = v, mobileError = null) } },
                            label = { Text(stringResource(R.string.hr_field_mobile)) },
                            isError = formState.mobileError != null,
                            supportingText = {
                                when {
                                    formState.mobileError != null -> Text(formState.mobileError)
                                    formState.normalizedMobilePreview != null -> Text("Normalized: ${formState.normalizedMobilePreview}")
                                    else -> Text(stringResource(R.string.hr_mobile_hint))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_hr_mobile_input"),
                        )

                        OutlinedTextField(
                            value = formState.email,
                            onValueChange = { v -> onUpdateForm { it.copy(email = v, emailError = null) } },
                            label = { Text(stringResource(R.string.hr_field_email)) },
                            isError = formState.emailError != null,
                            supportingText = formState.emailError?.let { err -> { Text(err) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_hr_email_input"),
                        )

                        OutlinedTextField(
                            value = formState.department,
                            onValueChange = { v -> onUpdateForm { it.copy(department = v) } },
                            label = { Text(stringResource(R.string.hr_field_department_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = formState.designation,
                            onValueChange = { v -> onUpdateForm { it.copy(designation = v) } },
                            label = { Text(stringResource(R.string.hr_field_designation_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = formState.joiningDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(joiningDateIso = v, joiningDateError = null) } },
                            label = { Text(stringResource(R.string.hr_field_joining_date)) },
                            isError = formState.joiningDateError != null,
                            supportingText = formState.joiningDateError?.let { err -> { Text(err) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_hr_joining_date_input"),
                        )
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.hr_initial_permissions_title))
            }

            item {
                PermissionsToggleCard(
                    permissions = formState.permissions,
                    onToggle = onTogglePermission,
                )
            }

            formState.submitError?.let { err ->
                item {
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                Button(
                    onClick = onSubmit,
                    enabled = !formState.isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("create_hr_submit_button"),
                ) {
                    if (formState.isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.hr_create_submit_button))
                }
            }
        }
    }
}

@Composable
fun EditHrScreen(
    formState: HrEditFormState,
    onUpdateForm: ((HrEditFormState) -> HrEditFormState) -> Unit,
    onSubmit: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("edit_hr_screen"),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hr_back))
                    }
                    Column {
                        Text(stringResource(R.string.hr_edit_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            formState.hrUserId,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.primary,
                        )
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
                        OutlinedTextField(
                            value = formState.fullName,
                            onValueChange = { v -> onUpdateForm { it.copy(fullName = v, fullNameError = null) } },
                            label = { Text(stringResource(R.string.hr_field_full_name)) },
                            isError = formState.fullNameError != null,
                            supportingText = formState.fullNameError?.let { err -> { Text(err) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = formState.mobile,
                            onValueChange = { v -> onUpdateForm { it.copy(mobile = v, mobileError = null) } },
                            label = { Text(stringResource(R.string.hr_field_mobile)) },
                            isError = formState.mobileError != null,
                            supportingText = formState.mobileError?.let { err -> { Text(err) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = formState.email,
                            onValueChange = { v -> onUpdateForm { it.copy(email = v, emailError = null) } },
                            label = { Text(stringResource(R.string.hr_field_email)) },
                            isError = formState.emailError != null,
                            supportingText = formState.emailError?.let { err -> { Text(err) } },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = formState.department,
                            onValueChange = { v -> onUpdateForm { it.copy(department = v) } },
                            label = { Text(stringResource(R.string.hr_field_department_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = formState.designation,
                            onValueChange = { v -> onUpdateForm { it.copy(designation = v) } },
                            label = { Text(stringResource(R.string.hr_field_designation_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = formState.joiningDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(joiningDateIso = v, joiningDateError = null) } },
                            label = { Text(stringResource(R.string.hr_field_joining_date)) },
                            isError = formState.joiningDateError != null,
                            supportingText = formState.joiningDateError?.let { err -> { Text(err) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            formState.submitError?.let { err ->
                item {
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                Button(
                    onClick = onSubmit,
                    enabled = !formState.isSubmitting,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("edit_hr_save_button"),
                ) {
                    Text(stringResource(R.string.hr_save_changes_button))
                }
            }
        }
    }
}

@Composable
fun HrPermissionsScreen(
    hrName: String,
    hrUserId: String,
    permissions: HrPermissions,
    isBusy: Boolean,
    onTogglePermission: (HrPermissionKey, Boolean) -> Unit,
    onSaveClicked: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("hr_permissions_screen"),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("hr_perms_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hr_back))
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.hr_permissions_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "$hrName ($hrUserId)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                FoundationCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = NavyPrimary)
                        Text(
                            text = stringResource(R.string.hr_permissions_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                PermissionsToggleCard(
                    permissions = permissions,
                    onToggle = onTogglePermission,
                )
            }

            item {
                Button(
                    onClick = onSaveClicked,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("hr_permissions_save_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.hr_save_permissions_button))
                }
            }
        }
    }
}

@Composable
private fun PermissionsToggleCard(
    permissions: HrPermissions,
    onToggle: (HrPermissionKey, Boolean) -> Unit,
) {
    FoundationCard {
        Column(modifier = Modifier.fillMaxWidth()) {
            HrPermissionKey.entries.forEachIndexed { idx, perm ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(perm.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (perm.isSensitive) {
                            StatusPillCustom(
                                label = stringResource(R.string.hr_sensitive_badge),
                                containerColor = StatusWarningBg,
                                contentColor = StatusWarningFg,
                            )
                        }
                    }
                    Switch(
                        checked = permissions.hasPermission(perm),
                        onCheckedChange = { enabled -> onToggle(perm, enabled) },
                        modifier = Modifier.testTag("hr_perm_switch_${perm.key}"),
                    )
                }
            }
        }
    }
}

@Composable
fun HrOneTimeCredentialDialog(
    handoff: HrCredentialHandoff,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hr_handoff_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.hr_handoff_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("HR: ${handoff.fullName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "User ID: ${handoff.hrUserId}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                )
                Text(
                    "Temporary Password: ${handoff.temporaryPassword}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("hr_handoff_dismiss_button"),
            ) {
                Text(stringResource(R.string.hr_handoff_done))
            }
        },
    )
}
