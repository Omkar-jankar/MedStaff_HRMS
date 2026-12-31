package com.example.presentation.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.SuperAdminGateState
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun SuperAdminLoginScreen(
    uiState: SuperAdminLoginUiState,
    gateState: SuperAdminGateState,
    onUserIdChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onRememberUserIdChanged: (Boolean) -> Unit,
    onLoginClicked: () -> Unit,
    onGoogleSignInClicked: (android.content.Context) -> Unit,
    onForgotPasswordClicked: () -> Unit,
    onDismissRecovery: () -> Unit,
    onRecoveryUserIdChanged: (String) -> Unit,
    onSubmitRecovery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    if (uiState.recoveryDialogOpen) {
        SecureRecoveryDialog(
            userId = uiState.recoveryUserId,
            isSubmitting = uiState.recoverySubmitting,
            resultMessage = uiState.recoveryResultMessage,
            onUserIdChanged = onRecoveryUserIdChanged,
            onSubmit = onSubmitRecovery,
            onDismiss = onDismissRecovery,
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = NavyPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = PureWhite.copy(alpha = 0.14f),
                                modifier = Modifier.size(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            StatusPillCustom(
                                label = stringResource(R.string.sa_single_admin_badge),
                                containerColor = PureWhite.copy(alpha = 0.16f),
                                contentColor = PureWhite,
                            )
                        }
                        Text(
                            text = stringResource(R.string.sa_login_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = PureWhite,
                        )
                        Text(
                            text = stringResource(R.string.sa_login_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            if (gateState is SuperAdminGateState.SessionExpired) {
                item {
                    NoticeBanner(
                        icon = Icons.Outlined.LockClock,
                        text = stringResource(R.string.sa_session_expired_banner),
                        bg = StatusWarningBg,
                        fg = StatusWarningFg,
                    )
                }
            }

            if (uiState.isLocked) {
                item {
                    val mins = uiState.lockoutRemainingSeconds / 60L
                    val secs = uiState.lockoutRemainingSeconds % 60L
                    NoticeBanner(
                        icon = Icons.Outlined.Block,
                        text = stringResource(
                            R.string.sa_lockout_banner_format,
                            String.format("%02d:%02d", mins, secs),
                        ),
                        bg = StatusErrorBg,
                        fg = StatusErrorFg,
                    )
                }
            }

            if (!uiState.errorMessage.isNullOrBlank()) {
                item {
                    NoticeBanner(
                        icon = Icons.Outlined.ErrorOutline,
                        text = uiState.errorMessage,
                        bg = StatusErrorBg,
                        fg = StatusErrorFg,
                    )
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.sa_credential_section),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            StatusPillCustom(
                                label = if (uiState.backendConfigured) {
                                    stringResource(R.string.status_verified)
                                } else {
                                    stringResource(R.string.sa_backend_pending)
                                },
                                containerColor = if (uiState.backendConfigured) StatusVerifiedBg else StatusReadyBg,
                                contentColor = if (uiState.backendConfigured) StatusVerifiedFg else StatusReadyFg,
                            )
                        }

                        OutlinedTextField(
                            value = uiState.userId,
                            onValueChange = onUserIdChanged,
                            label = { Text(stringResource(R.string.sa_user_id_label)) },
                            leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                            singleLine = true,
                            enabled = !uiState.isSubmitting && !uiState.isLocked,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("super_admin_user_id_input"),
                        )

                        OutlinedTextField(
                            value = uiState.password,
                            onValueChange = onPasswordChanged,
                            label = { Text(stringResource(R.string.sa_password_label)) },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = onTogglePasswordVisibility,
                                    modifier = Modifier.testTag("toggle_password_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (uiState.passwordVisible) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = stringResource(R.string.sa_toggle_password_cd),
                                    )
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (uiState.passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            enabled = !uiState.isSubmitting && !uiState.isLocked,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("super_admin_password_input"),
                        )

                        if (uiState.attemptsRemaining != null && !uiState.isLocked) {
                            Text(
                                text = stringResource(R.string.sa_attempts_remaining_format, uiState.attemptsRemaining),
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarningFg,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = uiState.rememberUserId,
                                    onCheckedChange = onRememberUserIdChanged,
                                    modifier = Modifier.testTag("remember_user_id_checkbox"),
                                )
                                Text(
                                    text = stringResource(R.string.sa_remember_user_id),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            TextButton(
                                onClick = onForgotPasswordClicked,
                                modifier = Modifier.testTag("forgot_password_button"),
                            ) {
                                Text(stringResource(R.string.sa_forgot_password))
                            }
                        }

                        Button(
                            onClick = onLoginClicked,
                            enabled = !uiState.isSubmitting && !uiState.isGoogleSigningIn && !uiState.isLocked,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("super_admin_login_button"),
                        ) {
                            if (uiState.isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = PureWhite,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.sa_signing_in))
                            } else {
                                Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.sa_login_button))
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f))
                            Text(
                                text = stringResource(R.string.sa_or_divider),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(modifier = Modifier.weight(1f))
                        }

                        OutlinedButton(
                            onClick = { onGoogleSignInClicked(context) },
                            enabled = !uiState.isGoogleSigningIn && !uiState.isSubmitting,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("google_sign_in_button"),
                        ) {
                            if (uiState.isGoogleSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.sa_signing_in))
                            } else {
                                Text(
                                    text = stringResource(R.string.sa_google_sign_in_button),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.sa_security_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                NoticeBanner(
                    icon = Icons.Outlined.Info,
                    text = stringResource(R.string.sa_no_public_registration_note),
                    bg = StatusReadyBg,
                    fg = StatusReadyFg,
                )
            }
        }
    }
}

@Composable
fun UnauthorizedAccessScreen(
    maskedIdentifier: String,
    reason: String,
    onSignOutClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        FoundationCard(modifier = Modifier.widthIn(max = 460.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = StatusErrorBg,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Block,
                            contentDescription = null,
                            tint = StatusErrorFg,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.sa_unauthorized_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = maskedIdentifier,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onSignOutClicked,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("unauthorized_sign_out_button"),
                ) {
                    Text(stringResource(R.string.sa_logout_button))
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = fg,
        )
    }
}

@Composable
private fun SecureRecoveryDialog(
    userId: String,
    isSubmitting: Boolean,
    resultMessage: String?,
    onUserIdChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sa_recovery_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.sa_recovery_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = onUserIdChanged,
                    label = { Text(stringResource(R.string.sa_user_id_label)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!resultMessage.isNullOrBlank()) {
                    Text(
                        text = resultMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting,
                modifier = Modifier.testTag("submit_recovery_button"),
            ) {
                Text(stringResource(R.string.sa_recovery_submit))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sa_cancel))
            }
        },
    )
}
