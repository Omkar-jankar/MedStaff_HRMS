package com.example.presentation.admindash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AdminDashboardCallerAccess
import com.example.models.AdminDashboardSnapshot
import com.example.models.AdminQuickActionKey
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.NavySecondary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHrDashboardScreen(
    uiState: AdminDashboardUiState,
    access: AdminDashboardCallerAccess,
    onRefresh: () -> Unit,
    onDismissError: () -> Unit,
    onQuickAction: (AdminQuickActionKey) -> Unit,
    onChangePassword: () -> Unit,
    onRevalidateSession: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!access.isAuthorizedDashboardRole) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
                .testTag("admin_hr_dashboard_unauthorized"),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = StatusErrorFg,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = stringResource(R.string.ad_unauthorized_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = stringResource(R.string.ad_unauthorized_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onSignOut) {
                        Text(stringResource(R.string.ad_sign_out))
                    }
                }
            }
        }
        return
    }

    val snapshot = uiState.snapshot
    val visiblePrimaryActions = remember(access) {
        primaryQuickActions().filter { access.isQuickActionAllowed(it.key) }
    }
    val visibleSecondaryActions = remember(access) {
        secondaryQuickActions().filter { access.isQuickActionAllowed(it.key) }
    }

    PullToRefreshBox(
        isRefreshing = uiState.refreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .testTag("admin_hr_dashboard_screen"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 600.dp
            val actionCols = if (isWide) 4 else 3
            val maxContentWidth = if (isWide) 920.dp else 640.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "hero") {
                    DashboardHeroHeader(
                        access = access,
                        uiState = uiState,
                        onRefresh = onRefresh,
                        modifier = Modifier.widthIn(max = maxContentWidth),
                    )
                }

                if (uiState.isOffline) {
                    item(key = "offline_banner") {
                        StatusBanner(
                            icon = Icons.Rounded.CloudOff,
                            text = stringResource(R.string.ad_offline_banner),
                            container = StatusWarningBg,
                            content = StatusWarningFg,
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("ad_offline_banner"),
                        )
                    }
                } else if (uiState.isShowingCached && uiState.isCacheStale) {
                    item(key = "stale_banner") {
                        StatusBanner(
                            icon = Icons.Rounded.Info,
                            text = stringResource(R.string.ad_stale_banner),
                            container = StatusReadyBg,
                            content = StatusReadyFg,
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("ad_stale_banner"),
                        )
                    }
                }

                uiState.errorMessage?.let { err ->
                    item(key = "error_banner") {
                        ErrorBanner(
                            message = err,
                            onRetry = onRefresh,
                            onDismiss = onDismissError,
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("ad_error_banner"),
                        )
                    }
                }

                if (snapshot?.dataTruncated == true) {
                    item(key = "truncated_banner") {
                        StatusBanner(
                            icon = Icons.Rounded.Info,
                            text = stringResource(R.string.ad_truncated_banner),
                            container = StatusReadyBg,
                            content = StatusReadyFg,
                            modifier = Modifier.widthIn(max = maxContentWidth),
                        )
                    }
                }

                if (uiState.loading && snapshot == null) {
                    item(key = "loading_state") {
                        LoadingStateCard(
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("ad_loading_state"),
                        )
                    }
                } else if (snapshot != null && snapshot.isEmpty && visiblePrimaryActions.isEmpty() && visibleSecondaryActions.isEmpty()) {
                    item(key = "no_perms_state") {
                        EmptyInfoCard(
                            title = stringResource(R.string.ad_no_permissions_title),
                            subtitle = stringResource(R.string.ad_no_permissions_subtitle),
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .testTag("ad_no_permissions_state"),
                        )
                    }
                } else {
                    if (snapshot != null) {
                        val hasKpis = snapshot.employees.available || snapshot.todayAttendance.available || access.hasAnyPendingApprovalAccess()
                        if (hasKpis) {
                            item(key = "kpi_section") {
                                WorkforceKpiSection(
                                    snapshot = snapshot,
                                    access = access,
                                    onQuickAction = onQuickAction,
                                    modifier = Modifier.widthIn(max = maxContentWidth),
                                )
                            }
                        }

                        if (snapshot.todayAttendance.available) {
                            item(key = "today_attendance") {
                                TodayAttendanceCard(
                                    snapshot = snapshot,
                                    onOpenAttendance = { onQuickAction(AdminQuickActionKey.ATTENDANCE) },
                                    modifier = Modifier.widthIn(max = maxContentWidth),
                                )
                            }
                        }

                        if (access.hasAnyPendingApprovalAccess()) {
                            item(key = "pending_approvals") {
                                PendingApprovalsCard(
                                    snapshot = snapshot,
                                    access = access,
                                    onQuickAction = onQuickAction,
                                    modifier = Modifier.widthIn(max = maxContentWidth),
                                )
                            }
                        }
                    }

                    if (visiblePrimaryActions.isNotEmpty()) {
                        item(key = "quick_actions") {
                            QuickActionsGridCard(
                                title = stringResource(R.string.ad_section_quick_actions),
                                actions = visiblePrimaryActions,
                                columns = actionCols,
                                onQuickAction = onQuickAction,
                                modifier = Modifier.widthIn(max = maxContentWidth),
                            )
                        }
                    }

                    if (snapshot != null) {
                        val hasAnalytics = snapshot.weeklyAttendance.isNotEmpty() ||
                            snapshot.monthlyAttendance.available ||
                            snapshot.departmentSummaries.isNotEmpty()
                        if (hasAnalytics) {
                            item(key = "analytics") {
                                AnalyticsSection(
                                    snapshot = snapshot,
                                    modifier = Modifier.widthIn(max = maxContentWidth),
                                )
                            }
                        }

                        if (access.canViewBirthdays && snapshot.employees.available) {
                            item(key = "birthdays") {
                                UpcomingBirthdaysCard(
                                    snapshot = snapshot,
                                    modifier = Modifier.widthIn(max = maxContentWidth),
                                )
                            }
                        }

                        if (access.canViewRecentActivities) {
                            item(key = "activities") {
                                RecentActivitiesCard(
                                    snapshot = snapshot,
                                    modifier = Modifier.widthIn(max = maxContentWidth),
                                )
                            }
                        }

                        if (snapshot.isEmpty) {
                            item(key = "empty_hint") {
                                EmptyInfoCard(
                                    title = stringResource(R.string.ad_empty_title),
                                    subtitle = stringResource(R.string.ad_empty_subtitle),
                                    modifier = Modifier
                                        .widthIn(max = maxContentWidth)
                                        .testTag("ad_empty_state"),
                                )
                            }
                        }
                    }

                    if (visibleSecondaryActions.isNotEmpty()) {
                        item(key = "more_modules") {
                            QuickActionsGridCard(
                                title = stringResource(R.string.ad_section_more_modules),
                                actions = visibleSecondaryActions,
                                columns = actionCols,
                                onQuickAction = onQuickAction,
                                modifier = Modifier.widthIn(max = maxContentWidth),
                            )
                        }
                    }
                }

                item(key = "session_security") {
                    SessionSecurityCard(
                        onChangePassword = onChangePassword,
                        onRevalidateSession = onRevalidateSession,
                        onSignOut = onSignOut,
                        modifier = Modifier.widthIn(max = maxContentWidth),
                    )
                }

                item(key = "spark_disclosure") {
                    Text(
                        text = stringResource(R.string.ad_spark_disclosure),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .widthIn(max = maxContentWidth)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardHeroHeader(
    access: AdminDashboardCallerAccess,
    uiState: AdminDashboardUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val todayLabel = remember {
        runCatching {
            LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.getDefault()))
        }.getOrDefault(LocalDate.now().toString())
    }
    val titleRes = if (access.isHospitalAdmin) R.string.ad_title_admin else R.string.ad_title_hr
    val roleBadgeRes = if (access.isHospitalAdmin) R.string.ad_role_admin_badge else R.string.ad_role_hr_badge
    val syncLabel = formatSyncLabel(uiState.lastSyncedEpochMs, uiState.isShowingCached)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(listOf(NavyPrimary, NavySecondary, MedicalTeal)),
            )
            .padding(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = PureWhite.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(roleBadgeRes),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("ad_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.ad_refresh),
                        tint = PureWhite,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = PureWhite,
                )
                val subtitle = listOfNotNull(
                    access.hospitalName.takeIf { it.isNotBlank() },
                    access.displayLabel.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank { stringResource(R.string.ad_subtitle_overview) }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PureWhite.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = PureWhite.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = todayLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Surface(
                    color = PureWhite.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = syncLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                uiState.snapshot?.openSupportCount?.takeIf { it > 0 }?.let { open ->
                    Surface(
                        color = StatusWarningBg,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ad_support_badge, open),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = StatusWarningFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkforceKpiSection(
    snapshot: AdminDashboardSnapshot,
    access: AdminDashboardCallerAccess,
    onQuickAction: (AdminQuickActionKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cards = buildList<@Composable (Modifier) -> Unit> {
        if (snapshot.employees.available) {
            add { m ->
                AdminKpiCard(
                    label = stringResource(R.string.ad_kpi_total_employees),
                    value = snapshot.employees.totalEmployees.toString(),
                    icon = Icons.Rounded.Groups,
                    accent = MedicalTeal,
                    accentBg = StatusVerifiedBg,
                    onClick = if (access.canViewEmployees) ({ onQuickAction(AdminQuickActionKey.EMPLOYEES) }) else null,
                    modifier = m.testTag("ad_kpi_total_employees"),
                )
            }
            add { m ->
                AdminKpiCard(
                    label = stringResource(R.string.ad_kpi_active_employees),
                    value = snapshot.employees.activeEmployees.toString(),
                    icon = Icons.Rounded.HowToReg,
                    accent = StatusVerifiedFg,
                    accentBg = StatusVerifiedBg,
                    onClick = if (access.canViewEmployees) ({ onQuickAction(AdminQuickActionKey.EMPLOYEES) }) else null,
                    modifier = m.testTag("ad_kpi_active_employees"),
                )
            }
            add { m ->
                AdminKpiCard(
                    label = stringResource(R.string.ad_kpi_inactive_employees),
                    value = snapshot.employees.inactiveEmployees.toString(),
                    icon = Icons.Rounded.PersonOff,
                    accent = StatusErrorFg,
                    accentBg = StatusErrorBg,
                    onClick = if (access.canViewEmployees) ({ onQuickAction(AdminQuickActionKey.EMPLOYEES) }) else null,
                    modifier = m.testTag("ad_kpi_inactive_employees"),
                )
            }
            if (access.canManageHr) {
                add { m ->
                    AdminKpiCard(
                        label = stringResource(R.string.ad_kpi_hr_accounts),
                        value = snapshot.employees.totalHrAccounts.toString(),
                        subtitle = stringResource(
                            R.string.ad_kpi_hr_sub,
                            snapshot.employees.activeHrAccounts,
                            snapshot.employees.pendingBackendHrAccounts,
                        ),
                        icon = Icons.Rounded.AdminPanelSettings,
                        accent = NavyPrimary,
                        accentBg = StatusReadyBg,
                        onClick = { onQuickAction(AdminQuickActionKey.HR_ACCOUNTS) },
                        modifier = m.testTag("ad_kpi_hr_accounts"),
                    )
                }
            }
        }
        if (snapshot.todayAttendance.available) {
            add { m ->
                AdminKpiCard(
                    label = stringResource(R.string.ad_kpi_today_present),
                    value = snapshot.todayAttendance.totalAttended.toString(),
                    icon = Icons.Rounded.CheckCircle,
                    accent = StatusVerifiedFg,
                    accentBg = StatusVerifiedBg,
                    onClick = { onQuickAction(AdminQuickActionKey.ATTENDANCE) },
                    modifier = m.testTag("ad_kpi_today_present"),
                )
            }
            add { m ->
                AdminKpiCard(
                    label = stringResource(R.string.ad_kpi_today_leave),
                    value = snapshot.todayAttendance.onLeave.toString(),
                    icon = Icons.Rounded.EventBusy,
                    accent = StatusReadyFg,
                    accentBg = StatusReadyBg,
                    onClick = if (access.canViewLeave) ({ onQuickAction(AdminQuickActionKey.LEAVE) }) else null,
                    modifier = m.testTag("ad_kpi_today_leave"),
                )
            }
        }
        if (access.hasAnyPendingApprovalAccess()) {
            add { m ->
                AdminKpiCard(
                    label = stringResource(R.string.ad_kpi_pending_total),
                    value = snapshot.pendingApprovals.totalVisible().toString(),
                    icon = Icons.Rounded.PendingActions,
                    accent = StatusWarningFg,
                    accentBg = StatusWarningBg,
                    modifier = m.testTag("ad_kpi_pending_total"),
                )
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title = stringResource(R.string.ad_section_workforce))
        cards.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { render -> render(Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TodayAttendanceCard(
    snapshot: AdminDashboardSnapshot,
    onOpenAttendance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = snapshot.todayAttendance
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionHeader(
                title = stringResource(R.string.ad_section_today_attendance),
                trailing = stringResource(R.string.ad_attendance_rate, today.attendanceRatePercent),
            )
            if (today.totalRecords == 0 && today.onLeave == 0) {
                Text(
                    text = stringResource(R.string.ad_att_no_records_today),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SegmentedAttendanceBar(stats = today)
                val extras = listOfNotNull(
                    today.pendingValidation.takeIf { it > 0 }?.let { "${stringResource(R.string.ad_att_pending_val)}: $it" },
                    today.incomplete.takeIf { it > 0 }?.let { "${stringResource(R.string.ad_att_incomplete)}: $it" },
                ).joinToString(" · ")
                if (extras.isNotBlank()) {
                    Text(
                        text = extras,
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusWarningFg,
                    )
                }
            }
            TextButton(onClick = onOpenAttendance, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.ad_qa_attendance))
            }
        }
    }
}

@Composable
private fun PendingApprovalsCard(
    snapshot: AdminDashboardSnapshot,
    access: AdminDashboardCallerAccess,
    onQuickAction: (AdminQuickActionKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pending = snapshot.pendingApprovals
    val rows = buildList {
        pending.leave?.takeIf { access.canViewLeave }?.let {
            add(Triple(R.string.ad_pending_leave, it, AdminQuickActionKey.LEAVE))
        }
        pending.attendanceCorrections?.takeIf { access.canViewCorrections }?.let {
            add(Triple(R.string.ad_pending_corrections, it, AdminQuickActionKey.CORRECTIONS))
        }
        pending.overtime?.takeIf { access.canViewOvertime }?.let {
            add(Triple(R.string.ad_pending_overtime, it, AdminQuickActionKey.OVERTIME))
        }
        pending.outdoorDuty?.takeIf { access.canViewOutdoorDuty }?.let {
            add(Triple(R.string.ad_pending_outdoor_duty, it, AdminQuickActionKey.OUTDOOR_DUTY))
        }
        pending.profileUpdates?.takeIf { access.canViewProfileRequests }?.let {
            add(Triple(R.string.ad_pending_profile_updates, it, AdminQuickActionKey.NOTIFICATIONS))
        }
        pending.loans?.takeIf { access.canViewLoans }?.let {
            add(Triple(R.string.ad_pending_loans, it, AdminQuickActionKey.LOANS))
        }
        pending.resignations?.takeIf { access.canViewExit }?.let {
            add(Triple(R.string.ad_pending_resignations, it, AdminQuickActionKey.EXIT))
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ad_pending_approvals_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SectionHeader(
                title = stringResource(R.string.ad_section_pending_approvals),
                trailing = pending.totalVisible().toString(),
            )
            if (rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.ad_pending_all_clear),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                rows.forEachIndexed { idx, (labelRes, count, actionKey) ->
                    PendingApprovalRow(
                        label = stringResource(labelRes),
                        count = count,
                        tag = "ad_pending_${actionKey.name.lowercase(Locale.US)}",
                        onClick = { onQuickAction(actionKey) },
                    )
                    if (idx < rows.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsSection(
    snapshot: AdminDashboardSnapshot,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title = stringResource(R.string.ad_section_analytics))

        if (snapshot.weeklyAttendance.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ad_weekly_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    if (snapshot.weeklyAttendance.all { it.total == 0 }) {
                        Text(
                            text = stringResource(R.string.ad_weekly_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        WeeklyAttendanceStackedChart(points = snapshot.weeklyAttendance)
                    }
                }
            }
        }

        if (snapshot.monthlyAttendance.available) {
            val monthly = snapshot.monthlyAttendance
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.ad_monthly_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = "${monthly.attendanceRatePercent}%",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MedicalTeal,
                        )
                    }
                    if (monthly.totalRecords == 0 && monthly.onLeave == 0) {
                        Text(
                            text = stringResource(R.string.ad_monthly_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { (monthly.attendanceRatePercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp)),
                            color = MedicalTeal,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.ad_monthly_records, monthly.totalRecords),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (snapshot.departmentSummaries.isNotEmpty()) {
            val maxCount = snapshot.departmentSummaries.maxOfOrNull { it.totalEmployees } ?: 1
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ad_department_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    snapshot.departmentSummaries.forEach { dept ->
                        DepartmentBarRow(item = dept, maxCount = maxCount)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionsGridCard(
    title: String,
    actions: List<QuickActionMeta>,
    columns: Int,
    onQuickAction: (AdminQuickActionKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title = title)
        actions.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { meta ->
                    QuickActionTile(
                        meta = meta,
                        onClick = { onQuickAction(meta.key) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun UpcomingBirthdaysCard(
    snapshot: AdminDashboardSnapshot,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ad_birthdays_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionHeader(title = stringResource(R.string.ad_section_birthdays))
            if (snapshot.upcomingBirthdays.isEmpty()) {
                Text(
                    text = stringResource(R.string.ad_birthdays_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                snapshot.upcomingBirthdays.forEachIndexed { idx, b ->
                    BirthdayRow(item = b)
                    if (idx < snapshot.upcomingBirthdays.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentActivitiesCard(
    snapshot: AdminDashboardSnapshot,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ad_activities_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionHeader(title = stringResource(R.string.ad_section_recent_activities))
            if (snapshot.recentActivities.isEmpty()) {
                Text(
                    text = stringResource(R.string.ad_activities_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                snapshot.recentActivities.forEachIndexed { idx, item ->
                    ActivityRow(item = item)
                    if (idx < snapshot.recentActivities.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionSecurityCard(
    onChangePassword: () -> Unit,
    onRevalidateSession: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = stringResource(R.string.ad_section_session))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onChangePassword,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ad_change_password_button"),
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ad_change_password), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onRevalidateSession,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ad_revalidate_button"),
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ad_revalidate_session), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ad_sign_out_button"),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ad_sign_out))
            }
        }
    }
}

@Composable
private fun StatusBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = container,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = content)
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StatusErrorBg,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = StatusErrorFg, modifier = Modifier.size(18.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall, color = StatusErrorFg, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.ad_error_dismiss)) }
                TextButton(onClick = onRetry) { Text(stringResource(R.string.ad_retry)) }
            }
        }
    }
}

@Composable
private fun LoadingStateCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(color = MedicalTeal)
            Text(
                text = stringResource(R.string.ad_loading_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = stringResource(R.string.ad_loading_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyInfoCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun formatSyncLabel(lastSyncedEpochMs: Long, isCached: Boolean): String {
    if (lastSyncedEpochMs <= 0L) return stringResource(R.string.ad_sync_cached)
    val diffMin = ((System.currentTimeMillis() - lastSyncedEpochMs) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 1L -> stringResource(R.string.ad_sync_just_now)
        diffMin < 60L -> stringResource(R.string.ad_sync_minutes_ago, diffMin.toInt())
        else -> stringResource(R.string.ad_sync_hours_ago, (diffMin / 60L).toInt())
    }.let { if (isCached) "$it · ${stringResource(R.string.ad_sync_cached)}" else it }
}
