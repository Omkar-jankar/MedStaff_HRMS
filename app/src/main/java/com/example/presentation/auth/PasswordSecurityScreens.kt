package com.example.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.models.UnifiedAuthSession
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedFg

@Composable
fun ForcePasswordChangeScreen(
    session: UnifiedAuthSession,
    uiState: UnifiedLoginUiState,
    onCurrentPasswordChanged: (String) -> Unit,
    onNewPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val minLen = uiState.securityConfig.passwordMinLength
    val strength = remember(uiState.currentPasswordInput, uiState.newPasswordInput, uiState.confirmPasswordInput, minLen) {
        AuthSecurityPolicy.validatePasswordStrength(
            newPassword = uiState.newPasswordInput,
            confirmPassword = uiState.confirmPasswordInput,
            previousOrTempPassword = uiState.currentPasswordInput,
            minLength = minLen,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("force_password_change_screen"),
        contentAlignment = Alignment.Center,
    ) {
        FoundationCard(modifier = Modifier.widthIn(max = 480.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LockReset,
                    contentDescription = null,
                    tint = NavyPrimary,
                    modifier = Modifier
                        .size(44.dp)
                        .align(Alignment.CenterHorizontally),
                )
                Text(
                    text = stringResource(R.string.auth_force_pw_change_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.auth_force_pw_change_desc, session.normalizedUserId),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = uiState.currentPasswordInput,
                    onValueChange = onCurrentPasswordChanged,
                    label = { Text(stringResource(R.string.auth_temp_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("force_pw_current_input"),
                )
                OutlinedTextField(
                    value = uiState.newPasswordInput,
                    onValueChange = onNewPasswordChanged,
                    label = { Text(stringResource(R.string.auth_new_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("force_pw_new_input"),
                )
                OutlinedTextField(
                    value = uiState.confirmPasswordInput,
                    onValueChange = onConfirmPasswordChanged,
                    label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("force_pw_confirm_input"),
                )

                PasswordChecklist(minLen = minLen, strength = strength)

                if (!uiState.changePasswordError.isNullOrBlank()) {
                    Text(
                        text = uiState.changePasswordError,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusErrorFg,
                        modifier = Modifier.testTag("force_pw_error_text"),
                    )
                }

                Button(
                    onClick = onSubmit,
                    enabled = !uiState.changePasswordBusy && uiState.currentPasswordInput.isNotEmpty() && strength.isValid,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("force_pw_submit_button"),
                ) {
                    Text(stringResource(R.string.auth_update_password_button))
                }
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("force_pw_logout_button"),
                ) {
                    Text(stringResource(R.string.sa_logout_button))
                }
            }
        }
    }
}

@Composable
fun ChangePasswordDialog(
    uiState: UnifiedLoginUiState,
    onCurrentPasswordChanged: (String) -> Unit,
    onNewPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val minLen = uiState.securityConfig.passwordMinLength
    val strength = remember(uiState.currentPasswordInput, uiState.newPasswordInput, uiState.confirmPasswordInput, minLen) {
        AuthSecurityPolicy.validatePasswordStrength(
            newPassword = uiState.newPasswordInput,
            confirmPassword = uiState.confirmPasswordInput,
            previousOrTempPassword = uiState.currentPasswordInput,
            minLength = minLen,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auth_change_pw_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = uiState.currentPasswordInput,
                    onValueChange = onCurrentPasswordChanged,
                    label = { Text(stringResource(R.string.auth_current_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = uiState.newPasswordInput,
                    onValueChange = onNewPasswordChanged,
                    label = { Text(stringResource(R.string.auth_new_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = uiState.confirmPasswordInput,
                    onValueChange = onConfirmPasswordChanged,
                    label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                PasswordChecklist(minLen = minLen, strength = strength)
                if (!uiState.changePasswordError.isNullOrBlank()) {
                    Text(uiState.changePasswordError, style = MaterialTheme.typography.bodySmall, color = StatusErrorFg)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !uiState.changePasswordBusy && uiState.currentPasswordInput.isNotEmpty() && strength.isValid,
                modifier = Modifier.testTag("dialog_change_pw_submit"),
            ) {
                Text(stringResource(R.string.auth_update_password_button))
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
fun ForgotResetPasswordDialog(
    uiState: UnifiedLoginUiState,
    onUserIdChanged: (String) -> Unit,
    onOtpChanged: (String) -> Unit,
    onNewPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onSubmitRequest: () -> Unit,
    onAdvanceToCodeStep: () -> Unit,
    onSubmitReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auth_reset_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (uiState.resetStep == 1) {
                    Text(
                        text = stringResource(R.string.auth_reset_step1_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = uiState.resetUserId,
                        onValueChange = onUserIdChanged,
                        label = { Text(stringResource(R.string.auth_user_id_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_user_id_input"),
                    )
                    TextButton(
                        onClick = onAdvanceToCodeStep,
                        modifier = Modifier.testTag("reset_have_code_button"),
                    ) {
                        Text(stringResource(R.string.auth_already_have_code))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.auth_reset_step2_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = uiState.resetUserId,
                        onValueChange = onUserIdChanged,
                        label = { Text(stringResource(R.string.auth_user_id_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = uiState.resetOtpCode,
                        onValueChange = onOtpChanged,
                        label = { Text(stringResource(R.string.auth_reset_code_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_otp_input"),
                    )
                    OutlinedTextField(
                        value = uiState.resetNewPassword,
                        onValueChange = onNewPasswordChanged,
                        label = { Text(stringResource(R.string.auth_new_password_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_new_pw_input"),
                    )
                    OutlinedTextField(
                        value = uiState.resetConfirmPassword,
                        onValueChange = onConfirmPasswordChanged,
                        label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_confirm_pw_input"),
                    )
                }

                if (!uiState.resetMessage.isNullOrBlank()) {
                    Text(
                        text = uiState.resetMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.resetIsError) StatusErrorFg else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("reset_feedback_text"),
                    )
                }
            }
        },
        confirmButton = {
            if (uiState.resetStep == 1) {
                Button(
                    onClick = onSubmitRequest,
                    enabled = !uiState.resetSubmitting,
                    modifier = Modifier.testTag("reset_request_submit_button"),
                ) {
                    Text(stringResource(R.string.auth_send_recovery_button))
                }
            } else {
                Button(
                    onClick = onSubmitReset,
                    enabled = !uiState.resetSubmitting,
                    modifier = Modifier.testTag("reset_confirm_submit_button"),
                ) {
                    Text(stringResource(R.string.auth_reset_password_button))
                }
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
private fun PasswordChecklist(
    minLen: Int,
    strength: com.example.models.PasswordStrengthResult,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CheckLine(strength.hasMinLength, stringResource(R.string.auth_pw_rule_len, minLen))
        CheckLine(strength.hasUppercase, stringResource(R.string.auth_pw_rule_upper))
        CheckLine(strength.hasLowercase, stringResource(R.string.auth_pw_rule_lower))
        CheckLine(strength.hasDigit, stringResource(R.string.auth_pw_rule_digit))
        CheckLine(strength.hasSpecialChar, stringResource(R.string.auth_pw_rule_special))
        CheckLine(strength.differsFromPrevious, stringResource(R.string.auth_pw_rule_differs))
        CheckLine(strength.matchesConfirmation, stringResource(R.string.auth_pw_rule_match))
    }
}

@Composable
private fun CheckLine(met: Boolean, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (met) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (met) StatusVerifiedFg else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (met) StatusVerifiedFg else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
