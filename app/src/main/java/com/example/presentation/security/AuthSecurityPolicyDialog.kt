package com.example.presentation.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AuthSecurityConfig

@Composable
fun AuthSecurityPolicyDialog(
    initialConfig: AuthSecurityConfig,
    isBusy: Boolean,
    onSave: (AuthSecurityConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var maxAttempts by remember(initialConfig) { mutableStateOf(initialConfig.maxFailedLoginAttempts.toString()) }
    var lockoutMins by remember(initialConfig) { mutableStateOf(initialConfig.lockoutDurationMinutes.toString()) }
    var sessionMins by remember(initialConfig) { mutableStateOf(initialConfig.sessionTimeoutMinutes.toString()) }
    var refreshDays by remember(initialConfig) { mutableStateOf(initialConfig.refreshTokenTtlDays.toString()) }
    var minPwLen by remember(initialConfig) { mutableStateOf(initialConfig.passwordMinLength.toString()) }
    var otpExpiry by remember(initialConfig) { mutableStateOf(initialConfig.otpExpiryMinutes.toString()) }
    var otpAttempts by remember(initialConfig) { mutableStateOf(initialConfig.otpMaxAttempts.toString()) }
    var googleEnabled by remember(initialConfig) { mutableStateOf(initialConfig.googleSignInEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auth_policy_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.auth_policy_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NumberField(maxAttempts, { maxAttempts = it }, stringResource(R.string.auth_policy_max_attempts))
                NumberField(lockoutMins, { lockoutMins = it }, stringResource(R.string.auth_policy_lockout_mins))
                NumberField(sessionMins, { sessionMins = it }, stringResource(R.string.auth_policy_session_mins))
                NumberField(refreshDays, { refreshDays = it }, stringResource(R.string.auth_policy_refresh_days))
                NumberField(minPwLen, { minPwLen = it }, stringResource(R.string.auth_policy_pw_min_len))
                NumberField(otpExpiry, { otpExpiry = it }, stringResource(R.string.auth_policy_otp_expiry))
                NumberField(otpAttempts, { otpAttempts = it }, stringResource(R.string.auth_policy_otp_attempts))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.auth_policy_google_toggle),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = googleEnabled,
                        onCheckedChange = { googleEnabled = it },
                        modifier = Modifier.testTag("policy_google_signin_switch"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = {
                    onSave(
                        initialConfig.copy(
                            maxFailedLoginAttempts = maxAttempts.toIntOrNull() ?: initialConfig.maxFailedLoginAttempts,
                            lockoutDurationMinutes = lockoutMins.toIntOrNull() ?: initialConfig.lockoutDurationMinutes,
                            sessionTimeoutMinutes = sessionMins.toIntOrNull() ?: initialConfig.sessionTimeoutMinutes,
                            refreshTokenTtlDays = refreshDays.toIntOrNull() ?: initialConfig.refreshTokenTtlDays,
                            passwordMinLength = minPwLen.toIntOrNull() ?: initialConfig.passwordMinLength,
                            otpExpiryMinutes = otpExpiry.toIntOrNull() ?: initialConfig.otpExpiryMinutes,
                            otpMaxAttempts = otpAttempts.toIntOrNull() ?: initialConfig.otpMaxAttempts,
                            googleSignInEnabled = googleEnabled,
                        ).sanitized(),
                    )
                },
                modifier = Modifier.testTag("policy_save_button"),
            ) {
                Text(stringResource(R.string.auth_policy_save_button))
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
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { next -> if (next.all { it.isDigit() } && next.length <= 4) onValueChange(next) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
