package com.example.presentation.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.SupportedLanguage
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UnifiedAuthGateState
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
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

/**
 * Single unified login screen for all four roles:
 * Super Admin, Hospital Admin, HR, and Employee.
 * - No role selector (role is determined ONLY after server authentication & verification).
 * - No public registration.
 * - Google Sign-In is hidden unless explicitly enabled by Super Admin in AuthSecurityConfig.
 */
@Composable
fun UnifiedLoginScreen(
    uiState: UnifiedLoginUiState,
    gateState: UnifiedAuthGateState,
    onUserIdChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onRememberUserIdChanged: (Boolean) -> Unit,
    onLoginClicked: () -> Unit,
    onForgotPasswordClicked: () -> Unit,
    onGoogleSignInClicked: (android.content.Context) -> Unit,
    onDismissResetDialog: () -> Unit,
    onResetUserIdChanged: (String) -> Unit,
    onResetOtpChanged: (String) -> Unit,
    onResetNewPasswordChanged: (String) -> Unit,
    onResetConfirmPasswordChanged: (String) -> Unit,
    onSubmitForgotPassword: () -> Unit,
    onAdvanceToCodeStep: () -> Unit,
    onSubmitResetConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    selectedLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    onLanguageSelected: (SupportedLanguage) -> Unit = {},
) {
    val context = LocalContext.current

    if (uiState.resetDialogOpen) {
        ForgotResetPasswordDialog(
            uiState = uiState,
            onUserIdChanged = onResetUserIdChanged,
            onOtpChanged = onResetOtpChanged,
            onNewPasswordChanged = onResetNewPasswordChanged,
            onConfirmPasswordChanged = onResetConfirmPasswordChanged,
            onSubmitRequest = onSubmitForgotPassword,
            onAdvanceToCodeStep = onAdvanceToCodeStep,
            onSubmitReset = onSubmitResetConfirm,
            onDismiss = onDismissResetDialog,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("unified_login_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .testTag("unified_login_list"),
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
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MedicalTeal.copy(alpha = 0.24f),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.LocalHospital,
                                            contentDescription = stringResource(R.string.app_name),
                                            tint = PureWhite,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PureWhite,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(R.string.auth_unified_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PureWhite.copy(alpha = 0.80f),
                                    )
                                }
                            }
                            LanguageTogglePill(
                                selectedLanguage = selectedLanguage,
                                onLanguageSelected = onLanguageSelected,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.auth_welcome_back_heading),
                            style = MaterialTheme.typography.headlineSmall,
                            color = PureWhite,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("login_welcome_back_heading"),
                        )
                        Text(
                            text = stringResource(R.string.auth_unified_login_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            if (gateState is UnifiedAuthGateState.SessionExpired) {
                item {
                    UnifiedNoticeBanner(
                        icon = Icons.Outlined.LockClock,
                        text = gateState.reason.ifBlank { stringResource(R.string.auth_err_session_expired) },
                        bg = StatusWarningBg,
                        fg = StatusWarningFg,
                        testTag = "auth_session_expired_banner",
                    )
                }
            }

            if (uiState.isLocked) {
                item {
                    val mins = uiState.lockoutRemainingSeconds / 60L
                    val secs = uiState.lockoutRemainingSeconds % 60L
                    UnifiedNoticeBanner(
                        icon = Icons.Outlined.Block,
                        text = stringResource(
                            R.string.auth_lockout_countdown_format,
                            String.format("%02d:%02d", mins, secs),
                        ),
                        bg = StatusErrorBg,
                        fg = StatusErrorFg,
                        testTag = "auth_lockout_banner",
                    )
                }
            }

            if (!uiState.infoMessage.isNullOrBlank()) {
                item {
                    UnifiedNoticeBanner(
                        icon = Icons.Outlined.CheckCircle,
                        text = uiState.infoMessage,
                        bg = StatusVerifiedBg,
                        fg = StatusVerifiedFg,
                        testTag = "auth_info_banner",
                    )
                }
            }

            if (!uiState.errorMessage.isNullOrBlank()) {
                item {
                    val label = localizedAuthErrorTitle(uiState.errorCode)
                    UnifiedNoticeBanner(
                        icon = Icons.Outlined.ErrorOutline,
                        text = if (label != null) "$label: ${uiState.errorMessage}" else uiState.errorMessage,
                        bg = StatusErrorBg,
                        fg = StatusErrorFg,
                        testTag = "auth_error_banner",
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
                                text = stringResource(R.string.auth_credentials_heading),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            StatusPillCustom(
                                label = if (uiState.backendConfigured) {
                                    stringResource(R.string.auth_backend_ready)
                                } else {
                                    stringResource(R.string.auth_backend_not_configured_badge)
                                },
                                containerColor = if (uiState.backendConfigured) StatusVerifiedBg else StatusWarningBg,
                                contentColor = if (uiState.backendConfigured) StatusVerifiedFg else StatusWarningFg,
                            )
                        }

                        OutlinedTextField(
                            value = uiState.userId,
                            onValueChange = onUserIdChanged,
                            label = { Text(stringResource(R.string.auth_user_id_label)) },
                            placeholder = { Text(stringResource(R.string.auth_user_id_placeholder)) },
                            leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                            singleLine = true,
                            enabled = !uiState.isSubmitting && !uiState.isLocked,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unified_user_id_input"),
                        )

                        OutlinedTextField(
                            value = uiState.password,
                            onValueChange = onPasswordChanged,
                            label = { Text(stringResource(R.string.sa_password_label)) },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = onTogglePasswordVisibility,
                                    modifier = Modifier.testTag("unified_toggle_password_visibility"),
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
                                .testTag("unified_password_input"),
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
                                    modifier = Modifier.testTag("unified_remember_user_id"),
                                )
                                Text(
                                    text = stringResource(R.string.sa_remember_user_id),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(
                                onClick = onForgotPasswordClicked,
                                modifier = Modifier.testTag("unified_forgot_password_button"),
                            ) {
                                Text(stringResource(R.string.sa_forgot_password))
                            }
                        }

                        Button(
                            onClick = onLoginClicked,
                            enabled = !uiState.isSubmitting && !uiState.isGoogleSigningIn && !uiState.isLocked,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("unified_sign_in_button"),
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
                                Text(stringResource(R.string.auth_sign_in_button))
                            }
                        }

                        // Google Sign-In is hidden unless explicitly enabled by Super Admin in platform config.
                        if (uiState.googleSignInEnabled) {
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
                                    .testTag("unified_google_sign_in_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.sa_google_sign_in_button),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        if (!uiState.backendConfigured) {
                            UnifiedNoticeBanner(
                                icon = Icons.Outlined.Info,
                                text = stringResource(R.string.auth_backend_pending_detail),
                                bg = StatusReadyBg,
                                fg = StatusReadyFg,
                                testTag = "auth_backend_pending_notice",
                            )
                        }
                    }
                }
            }

            item {
                UnifiedNoticeBanner(
                    icon = Icons.Outlined.Shield,
                    text = stringResource(R.string.auth_role_auto_detect_note),
                    bg = StatusReadyBg,
                    fg = StatusReadyFg,
                    testTag = "auth_no_role_selector_note",
                )
            }
        }
    }
}

@Composable
private fun localizedAuthErrorTitle(code: UnifiedAuthErrorCode?): String? = when (code) {
    UnifiedAuthErrorCode.INVALID_CREDENTIALS -> stringResource(R.string.auth_err_invalid_credentials)
    UnifiedAuthErrorCode.ACCOUNT_INACTIVE -> stringResource(R.string.auth_err_account_inactive)
    UnifiedAuthErrorCode.ACCOUNT_SUSPENDED -> stringResource(R.string.auth_err_account_suspended)
    UnifiedAuthErrorCode.HOSPITAL_INACTIVE -> stringResource(R.string.auth_err_hospital_inactive)
    UnifiedAuthErrorCode.HOSPITAL_SUSPENDED -> stringResource(R.string.auth_err_hospital_suspended)
    UnifiedAuthErrorCode.SUBSCRIPTION_EXPIRED -> stringResource(R.string.auth_err_subscription_expired)
    UnifiedAuthErrorCode.SUBSCRIPTION_SUSPENDED -> stringResource(R.string.auth_err_subscription_suspended)
    UnifiedAuthErrorCode.ACCOUNT_LOCKED -> stringResource(R.string.auth_err_account_locked)
    UnifiedAuthErrorCode.RATE_LIMITED -> stringResource(R.string.auth_err_rate_limited)
    UnifiedAuthErrorCode.SESSION_EXPIRED -> stringResource(R.string.auth_err_session_expired)
    UnifiedAuthErrorCode.SESSION_REVOKED -> stringResource(R.string.auth_err_session_revoked)
    UnifiedAuthErrorCode.BACKEND_NOT_CONFIGURED -> stringResource(R.string.auth_err_backend_not_configured)
    UnifiedAuthErrorCode.BACKEND_UNAVAILABLE -> stringResource(R.string.auth_err_backend_unavailable)
    UnifiedAuthErrorCode.NETWORK_UNAVAILABLE -> stringResource(R.string.auth_err_network_unavailable)
    UnifiedAuthErrorCode.PASSWORD_CHANGE_REQUIRED -> stringResource(R.string.auth_err_password_change_required)
    else -> null
}

@Composable
fun UnifiedNoticeBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    testTag: String? = null,
) {
    val base = Modifier
        .fillMaxWidth()
        .background(bg, RoundedCornerShape(12.dp))
        .padding(14.dp)
    Row(
        modifier = if (testTag != null) base.testTag(testTag) else base,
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
fun LanguageTogglePill(
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val nextLang = if (selectedLanguage == SupportedLanguage.ENGLISH) {
        SupportedLanguage.MARATHI
    } else {
        SupportedLanguage.ENGLISH
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = PureWhite.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.35f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.auth_lang_toggle_cd),
                onClick = { onLanguageSelected(nextLang) },
            )
            .testTag("auth_language_toggle"),
    ) {
        Text(
            text = if (selectedLanguage == SupportedLanguage.ENGLISH) {
                stringResource(R.string.auth_lang_mr)
            } else {
                stringResource(R.string.auth_lang_en)
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = PureWhite,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

