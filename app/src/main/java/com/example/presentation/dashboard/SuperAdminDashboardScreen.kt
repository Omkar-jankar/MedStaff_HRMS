package com.example.presentation.dashboard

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Domain
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.models.AlertSeverity
import com.example.models.HospitalFilter
import com.example.models.PlatformAuditLog
import com.example.models.PlatformMetrics
import com.example.models.SecurityAlert
import com.example.models.SuperAdminLockInfo
import com.example.models.SuperAdminSessionInfo
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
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
import com.example.utils.DateTimeUtils
import com.example.utils.SecuritySanitizer
import kotlinx.coroutines.delay

@Composable
fun SuperAdminDashboardScreen(
    session: SuperAdminSessionInfo,
    metricsState: UiState<PlatformMetrics>,
    lockInfo: SuperAdminLockInfo?,
    activitiesState: UiState<List<PlatformAuditLog>>,
    alertsState: UiState<List<SecurityAlert>>,
    onRefreshClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onAcknowledgeAlert: (String) -> Unit,
    onLogoutClicked: () -> Unit,
    onOpenHospitalList: (HospitalFilter) -> Unit = {},
    onOpenRegisterHospital: () -> Unit = {},
    onOpenSubscriptionPlans: () -> Unit = {},
    onOpenSubscriptionOverview: (com.example.models.SubscriptionFilter) -> Unit = {},
    onOpenAuthSecurityPolicy: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var remainingSeconds by remember(session.expiresAtEpochMs) {
        mutableLongStateOf(session.remainingSeconds())
    }

    LaunchedEffect(session.expiresAtEpochMs) {
        while (true) {
            remainingSeconds = session.remainingSeconds()
            delay(1000L)
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text(stringResource(R.string.sa_logout_confirm_title)) },
            text = { Text(stringResource(R.string.sa_logout_confirm_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        onLogoutClicked()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier.testTag("confirm_logout_button"),
                ) {
                    Text(stringResource(R.string.sa_logout_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SessionHeaderCard(
                    session = session,
                    remainingSeconds = remainingSeconds,
                    onRefreshClicked = onRefreshClicked,
                    onRevalidateClicked = onRevalidateClicked,
                )
            }

            item {
                SectionHeader(title = stringResource(R.string.sa_section_metrics))
            }

            item {
                when (metricsState) {
                    is UiState.Loading -> LoadingRowCard()
                    is UiState.Error -> ErrorRowCard(metricsState.message, onRefreshClicked)
                    is UiState.Success -> MetricsGrid(
                        metrics = metricsState.data,
                        onOpenHospitalList = onOpenHospitalList,
                    )
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.sub_section_metrics))
            }

            item {
                when (metricsState) {
                    is UiState.Loading -> LoadingRowCard()
                    is UiState.Error -> ErrorRowCard(metricsState.message, onRefreshClicked)
                    is UiState.Success -> SubscriptionMetricsGrid(
                        metrics = metricsState.data.subscriptionMetrics,
                        onOpenSubscriptionOverview = onOpenSubscriptionOverview,
                    )
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.sub_mgmt_card_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            StatusPillCustom(
                                label = stringResource(R.string.sub_phase_4_badge),
                                containerColor = StatusVerifiedBg,
                                contentColor = StatusVerifiedFg,
                            )
                        }
                        Text(
                            text = stringResource(R.string.sub_mgmt_card_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onOpenSubscriptionPlans,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_subscription_plans_button"),
                            ) {
                                Text(stringResource(R.string.sub_plans_short))
                            }
                            OutlinedButton(
                                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.EXPIRING_SOON) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_expiring_subscriptions_button"),
                            ) {
                                Text(stringResource(R.string.sub_expiring_short))
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.sa_section_hospital_mgmt))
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
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocalHospital,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.sa_hospital_mgmt_placeholder_title),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    StatusPillCustom(
                                        label = stringResource(R.string.sa_phase_3_badge),
                                        containerColor = StatusVerifiedBg,
                                        contentColor = StatusVerifiedFg,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.sa_hospital_mgmt_placeholder_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { onOpenHospitalList(HospitalFilter.ALL) },
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_manage_hospitals_button"),
                            ) {
                                Text(stringResource(R.string.sa_manage_hospitals_button))
                            }
                            OutlinedButton(
                                onClick = onOpenRegisterHospital,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_register_hospital_button"),
                            ) {
                                Text(stringResource(R.string.sa_register_hospital_button))
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.sa_section_platform_overview))
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OverviewKeyValue(
                            label = stringResource(R.string.sa_lock_status_label),
                            value = if (lockInfo?.initialized == true) {
                                stringResource(R.string.sa_locked_verified)
                            } else {
                                stringResource(R.string.sa_lock_server_enforced)
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        OverviewKeyValue(
                            label = stringResource(R.string.sa_auth_method_label),
                            value = session.authMethod.name,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        OverviewKeyValue(
                            label = stringResource(R.string.sa_session_id_label),
                            value = SecuritySanitizer.maskSessionId(session.sessionId),
                        )
                        OutlinedButton(
                            onClick = onOpenAuthSecurityPolicy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dashboard_auth_security_policy_button"),
                        ) {
                            Text(stringResource(R.string.auth_policy_open_button))
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.sa_section_recent_activities))
            }

            item {
                when (activitiesState) {
                    is UiState.Loading -> LoadingRowCard()
                    is UiState.Error -> ErrorRowCard(activitiesState.message, onRefreshClicked)
                    is UiState.Success -> {
                        if (activitiesState.data.isEmpty()) {
                            EmptySectionCard(
                                icon = Icons.Outlined.History,
                                text = stringResource(R.string.sa_empty_activities),
                            )
                        } else {
                            FoundationCard {
                                Column {
                                    activitiesState.data.take(10).forEachIndexed { idx, log ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                        AuditLogRow(log)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.sa_section_security_alerts))
            }

            item {
                when (alertsState) {
                    is UiState.Loading -> LoadingRowCard()
                    is UiState.Error -> ErrorRowCard(alertsState.message, onRefreshClicked)
                    is UiState.Success -> {
                        if (alertsState.data.isEmpty()) {
                            EmptySectionCard(
                                icon = Icons.Outlined.CheckCircle,
                                text = stringResource(R.string.sa_empty_alerts),
                            )
                        } else {
                            FoundationCard {
                                Column {
                                    alertsState.data.take(10).forEachIndexed { idx, alert ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                        SecurityAlertRow(alert = alert, onAcknowledge = onAcknowledgeAlert)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.sa_section_account_settings))
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRevalidateClicked,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("revalidate_session_button"),
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.sa_revalidate_button))
                        }
                        Button(
                            onClick = { showLogoutConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dashboard_logout_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.sa_logout_button))
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SessionHeaderCard(
    session: SuperAdminSessionInfo,
    remainingSeconds: Long,
    onRefreshClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
) {
    val mins = remainingSeconds / 60L
    val secs = remainingSeconds % 60L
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = PureWhite)
                    Text(
                        text = stringResource(R.string.sa_dashboard_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = PureWhite,
                    )
                }
                StatusPillCustom(
                    label = String.format("%02d:%02d", mins, secs),
                    containerColor = PureWhite.copy(alpha = 0.16f),
                    contentColor = PureWhite,
                )
            }
            Text(
                text = session.displayLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = PureWhite.copy(alpha = 0.85f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRefreshClicked,
                    colors = ButtonDefaults.buttonColors(containerColor = PureWhite, contentColor = NavyPrimary),
                    modifier = Modifier.testTag("dashboard_refresh_button"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.sa_refresh_button))
                }
                TextButton(
                    onClick = onRevalidateClicked,
                    colors = ButtonDefaults.textButtonColors(contentColor = PureWhite),
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.sa_verify_role_button))
                }
            }
        }
    }
}

@Composable
private fun MetricsGrid(
    metrics: PlatformMetrics,
    onOpenHospitalList: (HospitalFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = Icons.Outlined.Domain,
                label = stringResource(R.string.metric_total_hospitals),
                value = metrics.totalHospitals.toString(),
                onClick = { onOpenHospitalList(HospitalFilter.ALL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_total_hospitals"),
            )
            MetricTile(
                icon = Icons.Outlined.CheckCircle,
                label = stringResource(R.string.metric_active_hospitals),
                value = metrics.activeHospitals.toString(),
                onClick = { onOpenHospitalList(HospitalFilter.ACTIVE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_active_hospitals"),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = Icons.Outlined.PauseCircle,
                label = stringResource(R.string.metric_inactive_hospitals),
                value = metrics.inactiveHospitals.toString(),
                onClick = { onOpenHospitalList(HospitalFilter.INACTIVE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_inactive_hospitals"),
            )
            MetricTile(
                icon = Icons.Outlined.Block,
                label = stringResource(R.string.metric_suspended_hospitals),
                value = metrics.suspendedHospitals.toString(),
                onClick = { onOpenHospitalList(HospitalFilter.SUSPENDED) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_suspended_hospitals"),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = Icons.Outlined.AdminPanelSettings,
                label = stringResource(R.string.metric_total_admins),
                value = metrics.totalHospitalAdmins.toString(),
                onClick = { onOpenHospitalList(HospitalFilter.WITH_ADMIN) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_total_admins"),
            )
            MetricTile(
                icon = Icons.Outlined.Groups,
                label = stringResource(R.string.metric_total_hr),
                value = metrics.totalHrUsers.toString(),
                modifier = Modifier.weight(1f),
            )
        }
        MetricTile(
            icon = Icons.Outlined.Badge,
            label = stringResource(R.string.metric_total_employees),
            value = metrics.totalEmployees.toString(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SubscriptionMetricsGrid(
    metrics: com.example.models.SubscriptionMetrics,
    onOpenSubscriptionOverview: (com.example.models.SubscriptionFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = Icons.Outlined.Domain,
                label = stringResource(R.string.metric_total_subscriptions),
                value = metrics.totalSubscriptions.toString(),
                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.ALL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_total_subscriptions"),
            )
            MetricTile(
                icon = Icons.Outlined.CheckCircle,
                label = stringResource(R.string.metric_active_subscriptions),
                value = metrics.activeSubscriptions.toString(),
                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.ACTIVE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_active_subscriptions"),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = Icons.Outlined.VerifiedUser,
                label = stringResource(R.string.metric_trial_subscriptions),
                value = metrics.trialSubscriptions.toString(),
                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.TRIAL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_trial_subscriptions"),
            )
            MetricTile(
                icon = Icons.Outlined.WarningAmber,
                label = stringResource(R.string.metric_expired_subscriptions),
                value = metrics.expiredSubscriptions.toString(),
                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.EXPIRED) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_expired_subscriptions"),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = Icons.Outlined.Block,
                label = stringResource(R.string.metric_suspended_subscriptions),
                value = metrics.suspendedSubscriptions.toString(),
                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.SUSPENDED) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_suspended_subscriptions"),
            )
            MetricTile(
                icon = Icons.Outlined.History,
                label = stringResource(R.string.metric_upcoming_expiries),
                value = metrics.upcomingExpiries.toString(),
                onClick = { onOpenSubscriptionOverview(com.example.models.SubscriptionFilter.EXPIRING_SOON) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("metric_card_upcoming_expiries"),
            )
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    FoundationCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(clickMod)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun OverviewKeyValue(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun AuditLogRow(log: PlatformAuditLog) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(log.eventType, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = "${log.actorIdentifierMasked} • ${DateTimeUtils.formatTimestamp(log.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val (bg, fg) = when (log.outcome) {
            "SUCCESS" -> StatusVerifiedBg to StatusVerifiedFg
            "DENIED", "LOCKED" -> StatusErrorBg to StatusErrorFg
            else -> StatusReadyBg to StatusReadyFg
        }
        StatusPillCustom(label = log.outcome, containerColor = bg, contentColor = fg)
    }
}

@Composable
private fun SecurityAlertRow(
    alert: SecurityAlert,
    onAcknowledge: (String) -> Unit,
) {
    val (bg, fg) = when (alert.parsedSeverity()) {
        AlertSeverity.CRITICAL, AlertSeverity.HIGH -> StatusErrorBg to StatusErrorFg
        AlertSeverity.MEDIUM -> StatusWarningBg to StatusWarningFg
        AlertSeverity.LOW -> StatusReadyBg to StatusReadyFg
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                Text(alert.category, style = MaterialTheme.typography.titleSmall)
            }
            StatusPillCustom(label = alert.severity, containerColor = bg, contentColor = fg)
        }
        Text(alert.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!alert.acknowledged && alert.id.isNotBlank()) {
            TextButton(onClick = { onAcknowledge(alert.id) }) {
                Text(stringResource(R.string.sa_acknowledge_button))
            }
        }
    }
}

@Composable
private fun EmptySectionCard(icon: ImageVector, text: String) {
    FoundationCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LoadingRowCard() {
    FoundationCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.action_verifying), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ErrorRowCard(message: String, onRetry: () -> Unit) {
    FoundationCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onRetry) {
                Text(stringResource(R.string.sa_refresh_button))
            }
        }
    }
}
