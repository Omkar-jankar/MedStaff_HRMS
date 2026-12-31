package com.example.presentation.hospitals

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun CreateHospitalAdminDialog(
    state: HospitalAdminFormState,
    onUpdateForm: ((HospitalAdminFormState) -> HospitalAdminFormState) -> Unit,
    onRegenerateCredentials: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hosp_admin_create_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.hosp_admin_linked_hospital_format, state.hospitalId),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                    color = NavyPrimary,
                )
                Text(
                    text = stringResource(R.string.hosp_admin_rules_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!state.errorMessage.isNullOrBlank()) {
                    Text(
                        text = state.errorMessage,
                        color = StatusErrorFg,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                OutlinedTextField(
                    value = state.fullName,
                    onValueChange = { v -> onUpdateForm { it.copy(fullName = v) } },
                    label = { Text(stringResource(R.string.hosp_admin_name_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_full_name_input"),
                )
                OutlinedTextField(
                    value = state.mobile,
                    onValueChange = { v -> onUpdateForm { it.copy(mobile = v) } },
                    label = { Text(stringResource(R.string.hosp_admin_mobile_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_mobile_input"),
                )
                OutlinedTextField(
                    value = state.email,
                    onValueChange = { v -> onUpdateForm { it.copy(email = v) } },
                    label = { Text(stringResource(R.string.hosp_admin_email_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_email_input"),
                )
                OutlinedTextField(
                    value = state.userId,
                    onValueChange = { },
                    readOnly = true,
                    label = { Text(stringResource(R.string.hosp_admin_userid_label)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                    trailingIcon = {
                        IconButton(onClick = onRegenerateCredentials) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.hosp_regenerate_button),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_user_id_field"),
                )
                OutlinedTextField(
                    value = state.temporaryPassword,
                    onValueChange = { },
                    readOnly = true,
                    label = { Text(stringResource(R.string.hosp_admin_temp_password_label)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                    visualTransformation = if (state.passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { onUpdateForm { it.copy(passwordVisible = !it.passwordVisible) } },
                        ) {
                            Icon(
                                imageVector = if (state.passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(R.string.sa_toggle_password_cd),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_temp_password_field"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.testTag("submit_create_admin_button"),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PureWhite)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(stringResource(R.string.hosp_admin_create_submit))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sa_cancel))
            }
        },
    )
}

@Composable
fun OneTimeCredentialHandoffDialog(
    handoff: OneTimeCredentialHandoff,
    onDismiss: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hosp_admin_handoff_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = handoff.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusWarningFg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StatusWarningBg, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                )
                CopyRow(
                    label = stringResource(R.string.hosp_admin_userid_label),
                    value = handoff.userId,
                    onCopy = { clipboard.setText(AnnotatedString(handoff.userId)) },
                )
                CopyRow(
                    label = stringResource(R.string.hosp_admin_temp_password_label),
                    value = handoff.temporaryPassword,
                    onCopy = { clipboard.setText(AnnotatedString(handoff.temporaryPassword)) },
                )
                Text(
                    text = stringResource(R.string.hosp_admin_one_time_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("dismiss_handoff_button"),
            ) {
                Text(stringResource(R.string.hosp_admin_handoff_done))
            }
        },
    )
}

@Composable
private fun CopyRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.SemiBold,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = label,
            )
        }
    }
}
