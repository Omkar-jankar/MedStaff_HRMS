package com.example.presentation.ess

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.EssHelper
import com.example.models.EssModuleKey
import com.example.models.EssNotificationFilter
import com.example.models.EssNotificationItem
import com.example.models.EssProfileUpdateFormInput
import com.example.models.EssSummaryCardData
import com.example.models.EssSummaryCardKey
import com.example.models.UnifiedAuthSession
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.NavySecondary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EmployeeEssDashboardScreen(
    session: UnifiedAuthSession,
    state: EssUiState,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenModule: (EssModuleKey) -> Unit,
    onOpenQuickCorrection: () -> Unit,
    onOpenQuickLeave: () -> Unit,
    onOpenQuickLoan: () -> Unit,
    onOpenIdCard: () -> Unit,
    onOpenEmploymentDocs: () -> Unit,
    onSubmitProfileUpdate: (EssProfileUpdateFormInput) -> Unit,
    onCancelProfileUpdate: (String) -> Unit,
    onSelectNotifFilter: (EssNotificationFilter) -> Unit,
    onMarkNotifRead: (EssNotificationItem) -> Unit,
    onMarkAllNotifRead: () -> Unit,
    onSubmitSupportRequest: (String, String, String, String) -> Unit,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
    modifier: Modifier = Modifier,
    notificationUnreadOverride: Int? = null,
    notificationCenterContent: (@Composable () -> Unit)? = null,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val unreadCount = notificationUnreadOverride ?: state.snapshot.unreadNotificationsCount

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("ess_dashboard_screen"),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (selectedTab) {
                0 -> EssHomeTabContent(
                    session = session,
                    state = state,
                    onRefresh = onRefresh,
                    onSearchChange = onSearchChange,
                    onOpenModule = { key ->
                        when (key) {
                            EssModuleKey.MY_PROFILE -> selectedTab = 3
                            EssModuleKey.NOTIFICATIONS -> selectedTab = 2
                            else -> onOpenModule(key)
                        }
                    },
                    onOpenQuickCorrection = onOpenQuickCorrection,
                    onOpenQuickLeave = onOpenQuickLeave,
                    onOpenQuickLoan = onOpenQuickLoan,
                    onOpenAllModules = { selectedTab = 1 },
                    onChangePasswordClicked = onChangePasswordClicked,
                    onRevalidateClicked = onRevalidateClicked,
                    onLogoutClicked = onLogoutClicked,
                )
                1 -> EssModulesDirectoryTab(
                    state = state,
                    onOpenModule = { key ->
                        when (key) {
                            EssModuleKey.MY_PROFILE -> selectedTab = 3
                            EssModuleKey.NOTIFICATIONS -> selectedTab = 2
                            else -> onOpenModule(key)
                        }
                    },
                    onOpenDocumentsHub = { onOpenModule(EssModuleKey.DOCUMENTS) },
                    onOpenIdCard = onOpenIdCard,
                    onOpenEmploymentDocs = onOpenEmploymentDocs,
                )
                2 -> if (notificationCenterContent != null) {
                    notificationCenterContent()
                } else {
                    EssNotificationsContent(
                        state = state,
                        onSelectFilter = onSelectNotifFilter,
                        onMarkRead = onMarkNotifRead,
                        onMarkAllRead = onMarkAllNotifRead,
                        onNavigateModule = { mod ->
                            when (mod) {
                                EssModuleKey.MY_PROFILE -> selectedTab = 3
                                EssModuleKey.NOTIFICATIONS -> Unit
                                else -> onOpenModule(mod)
                            }
                        },
                    )
                }
                3 -> EssProfileContent(
                    session = session,
                    state = state,
                    onSubmitUpdateRequest = onSubmitProfileUpdate,
                    onCancelUpdateRequest = onCancelProfileUpdate,
                    onChangePasswordClicked = onChangePasswordClicked,
                    onRevalidateClicked = onRevalidateClicked,
                    onLogoutClicked = onLogoutClicked,
                )
            }
        }

        NavigationBar(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("ess_bottom_nav"),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            NavigationBarItem(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                label = { Text(stringResource(R.string.ess_nav_home)) },
                modifier = Modifier.testTag("ess_nav_home"),
            )
            NavigationBarItem(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                icon = { Icon(Icons.Outlined.GridView, contentDescription = null) },
                label = { Text(stringResource(R.string.ess_nav_actions)) },
                modifier = Modifier.testTag("ess_nav_modules"),
            )
            NavigationBarItem(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                icon = {
                    BadgedBox(
                        badge = {
                            if (unreadCount > 0) {
                                Badge { Text(if (unreadCount > 99) "99+" else unreadCount.toString()) }
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.Notifications, contentDescription = null)
                    }
                },
                label = { Text(stringResource(R.string.ess_nav_alerts)) },
                modifier = Modifier.testTag("ess_nav_alerts"),
            )
            NavigationBarItem(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                icon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                label = { Text(stringResource(R.string.ess_nav_profile)) },
                modifier = Modifier.testTag("ess_nav_profile"),
            )
        }
    }
}

@Composable
private fun EssHomeTabContent(
    session: UnifiedAuthSession,
    state: EssUiState,
    onRefresh: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenModule: (EssModuleKey) -> Unit,
    onOpenQuickCorrection: () -> Unit,
    onOpenQuickLeave: () -> Unit,
    onOpenQuickLoan: () -> Unit,
    onOpenAllModules: () -> Unit,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
) {
    val snap = state.snapshot
    val greetingRes = when (snap.greetingKey) {
        "afternoon" -> R.string.ess_greeting_afternoon
        "evening" -> R.string.ess_greeting_evening
        "night" -> R.string.ess_greeting_night
        else -> R.string.ess_greeting_morning
    }
    val enabledModules = EssModuleKey.entries.filter { EssHelper.isModuleEnabled(state.config, it) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .testTag("ess_home_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Navy -> Cyan Hero Header
        item {
            EssHeroHeaderCard(
                greeting = stringResource(greetingRes),
                fullName = snap.fullName.ifBlank { session.displayLabel },
                employeeCode = snap.employeeCode.ifBlank { session.employeeId.orEmpty() },
                department = snap.departmentName,
                designation = snap.designationName,
                employmentStatus = snap.employmentStatus.ifBlank { "ACTIVE" },
                todayDateIso = snap.todayDateIso.ifBlank { EssHelper.todayIso() },
                lastSyncedEpochMs = state.lastSyncedEpochMs,
                isOnline = state.isOnline,
                refreshing = state.refreshing,
                onRefresh = onRefresh,
            )
        }

        // Offline / Stale Cache Banner
        if (!state.isOnline || state.isFromCache) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusWarningBg,
                    modifier = Modifier.fillMaxWidth().testTag("ess_offline_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (state.isCacheStale) {
                                "${stringResource(R.string.ess_offline_cached)} • ${stringResource(R.string.ess_stale_banner)}"
                            } else {
                                stringResource(R.string.ess_offline_cached)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                        )
                    }
                }
            }
        }

        // Loading state
        if (state.loading && state.employee == null && !state.isFromCache) {
            item {
                FoundationCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MedicalTeal)
                        Text(stringResource(R.string.ess_dashboard_title), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Scoped Search Bar
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.ess_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("ess_search_input"),
            )
            if (state.searchQuery.isNotBlank() && state.searchResults.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                FoundationCard {
                    Column(modifier = Modifier.padding(8.dp)) {
                        state.searchResults.take(6).forEach { hit ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSearchChange("")
                                        onOpenModule(hit.module)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(hit.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(hit.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Outlined.Info, contentDescription = null, tint = MedicalTeal, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Quick Action Chips
        item {
            Text(stringResource(R.string.ess_quick_actions), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.ATTENDANCE)) {
                    item {
                        AssistChip(
                            onClick = onOpenQuickCorrection,
                            label = { Text("Correction") },
                            leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.height(48.dp).testTag("ess_quick_correction"),
                        )
                    }
                }
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.LEAVE)) {
                    item {
                        AssistChip(
                            onClick = onOpenQuickLeave,
                            label = { Text(stringResource(R.string.ess_mod_leave)) },
                            leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.height(48.dp).testTag("ess_quick_leave"),
                        )
                    }
                }
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.LOAN_ADVANCE)) {
                    item {
                        AssistChip(
                            onClick = onOpenQuickLoan,
                            label = { Text(stringResource(R.string.ess_mod_loan)) },
                            leadingIcon = { Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.height(48.dp).testTag("ess_quick_loan"),
                        )
                    }
                }
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.SALARY_SLIPS)) {
                    item {
                        AssistChip(
                            onClick = { onOpenModule(EssModuleKey.SALARY_SLIPS) },
                            label = { Text(stringResource(R.string.ess_mod_salary)) },
                            leadingIcon = { Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.height(48.dp).testTag("ess_quick_salary"),
                        )
                    }
                }
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.HELP_SUPPORT)) {
                    item {
                        AssistChip(
                            onClick = { onOpenModule(EssModuleKey.HELP_SUPPORT) },
                            label = { Text(stringResource(R.string.ess_mod_support)) },
                            leadingIcon = { Icon(Icons.Outlined.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.height(48.dp).testTag("ess_quick_support"),
                        )
                    }
                }
            }
        }

        // Configurable 10 Summary Cards (2-column grid)
        item {
            Text(stringResource(R.string.ess_summary_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        items(state.summaryCards.chunked(2)) { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { card ->
                    EssSummaryTile(
                        card = card,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenModule(card.targetModule) },
                    )
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }

        // HR Announcements Preview
        if (state.config.announcementsVisible && state.announcements.any { it.active }) {
            val latest = state.announcements.first { it.active }
            item {
                FoundationCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenModule(EssModuleKey.NOTIFICATIONS) }
                        .testTag("ess_announcement_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MedicalTealContainer,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Campaign, contentDescription = null, tint = OnMedicalTealContainer, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.ess_announcements_title), style = MaterialTheme.typography.labelSmall, color = MedicalTeal, fontWeight = FontWeight.Bold)
                            Text(latest.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(latest.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Quick Access Modules Preview (first 9 in 3x3 + "View all")
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.ess_modules_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onOpenAllModules, modifier = Modifier.height(48.dp)) {
                    Text("All (${enabledModules.size})")
                }
            }
        }
        items(enabledModules.chunked(3)) { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { modKey ->
                    EssModuleGridTile(
                        moduleKey = modKey,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenModule(modKey) },
                    )
                }
                repeat(3 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }

        // Honest Spark Free Disclosure Banner
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MedicalTeal, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.ess_spark_disclosure),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Account Security Quick Strip
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onChangePasswordClicked,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("role_change_password_button"),
                ) {
                    Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Password", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onRevalidateClicked,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("role_revalidate_session_button"),
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Verify", maxLines = 1)
                }
                Button(
                    onClick = onLogoutClicked,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("role_logout_button"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Logout", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EssHeroHeaderCard(
    greeting: String,
    fullName: String,
    employeeCode: String,
    department: String,
    designation: String,
    employmentStatus: String,
    todayDateIso: String,
    lastSyncedEpochMs: Long,
    isOnline: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val initials = fullName.trim().split(" ").mapNotNull { it.firstOrNull()?.uppercaseChar() }.take(2).joinToString("").ifEmpty { "EM" }
    val syncText = if (lastSyncedEpochMs > 0L) {
        SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(lastSyncedEpochMs))
    } else {
        stringResource(R.string.ess_not_available)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(NavyPrimary, NavySecondary, MedicalTeal)))
            .padding(18.dp)
            .testTag("ess_hero_header"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$greeting • $todayDateIso",
                    style = MaterialTheme.typography.labelMedium,
                    color = PureWhite.copy(alpha = 0.85f),
                )
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("ess_refresh_button")) {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PureWhite)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.ess_refresh), tint = PureWhite)
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = PureWhite.copy(alpha = 0.2f),
                    modifier = Modifier.size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(initials, style = MaterialTheme.typography.titleLarge, color = PureWhite, fontWeight = FontWeight.Bold)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(fullName, style = MaterialTheme.typography.titleLarge, color = PureWhite, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (employeeCode.isNotBlank()) {
                        Text(employeeCode, style = MaterialTheme.typography.bodySmall, color = PureWhite.copy(alpha = 0.88f))
                    }
                    val roleLine = listOf(designation, department).filter { it.isNotBlank() }.joinToString(" • ")
                    if (roleLine.isNotBlank()) {
                        Text(roleLine, style = MaterialTheme.typography.bodySmall, color = PureWhite.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPillCustom(
                    label = employmentStatus.replace('_', ' '),
                    containerColor = PureWhite.copy(alpha = 0.2f),
                    contentColor = PureWhite,
                )
                Text(
                    text = "${if (isOnline) "● Online" else "○ Offline"} • ${stringResource(R.string.ess_last_synced, syncText)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PureWhite.copy(alpha = 0.86f),
                )
            }
        }
    }
}

@Composable
private fun EssSummaryTile(
    card: EssSummaryCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val (bg, fg) = when {
        card.isUnavailable -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        card.key == EssSummaryCardKey.LOAN_OUTSTANDING -> StatusWarningBg to StatusWarningFg
        card.key == EssSummaryCardKey.LATEST_SALARY_SLIP -> StatusVerifiedBg to StatusVerifiedFg
        card.key == EssSummaryCardKey.NOTIFICATIONS && card.value.startsWith("0 ").not() -> StatusErrorBg to StatusErrorFg
        else -> MedicalTealContainer.copy(alpha = 0.65f) to OnMedicalTealContainer
    }
    Card(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("ess_card_${card.key.key.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = essSummaryCardLabel(card.key),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(shape = CircleShape, color = bg, modifier = Modifier.size(24.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(essSummaryIcon(card.key), contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                    }
                }
            }
            Text(
                text = card.value,
                style = MaterialTheme.typography.titleMedium,
                color = if (card.isUnavailable) MaterialTheme.colorScheme.onSurfaceVariant else NavyPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.subtitle.isNotBlank()) {
                Text(
                    text = card.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EssModuleGridTile(
    moduleKey: EssModuleKey,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("ess_mod_${moduleKey.key.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MedicalTealContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(essModuleIcon(moduleKey), contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(22.dp))
                }
            }
            Text(
                text = essModuleLabel(moduleKey),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EssModulesDirectoryTab(
    state: EssUiState,
    onOpenModule: (EssModuleKey) -> Unit,
    onOpenDocumentsHub: () -> Unit,
    onOpenIdCard: () -> Unit,
    onOpenEmploymentDocs: () -> Unit,
) {
    val enabled = EssModuleKey.entries.filter { EssHelper.isModuleEnabled(state.config, it) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.ess_modules_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        items(enabled.chunked(3)) { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { modKey ->
                    EssModuleGridTile(
                        moduleKey = modKey,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenModule(modKey) },
                    )
                }
                repeat(3 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
        if (EssHelper.isModuleEnabled(state.config, EssModuleKey.DOCUMENTS)) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ess_docs_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenIdCard, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("ID Card", maxLines = 1)
                            }
                            OutlinedButton(onClick = onOpenEmploymentDocs, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text("HR Docs", maxLines = 1)
                            }
                            Button(
                                onClick = onOpenDocumentsHub,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text("All Docs", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun essModuleLabel(key: EssModuleKey): String = when (key) {
    EssModuleKey.MY_PROFILE -> stringResource(R.string.ess_mod_profile)
    EssModuleKey.ATTENDANCE -> stringResource(R.string.ess_mod_attendance)
    EssModuleKey.LEAVE -> stringResource(R.string.ess_mod_leave)
    EssModuleKey.MY_SHIFT -> stringResource(R.string.ess_mod_shift)
    EssModuleKey.DUTY_ROSTER -> stringResource(R.string.ess_mod_roster)
    EssModuleKey.OVERTIME -> stringResource(R.string.ess_mod_overtime)
    EssModuleKey.OUTDOOR_DUTY -> stringResource(R.string.ess_mod_outdoor)
    EssModuleKey.SALARY_SLIPS -> stringResource(R.string.ess_mod_salary)
    EssModuleKey.LOAN_ADVANCE -> stringResource(R.string.ess_mod_loan)
    EssModuleKey.DOCUMENTS -> stringResource(R.string.ess_mod_documents)
    EssModuleKey.NOTIFICATIONS -> stringResource(R.string.ess_mod_notifications)
    EssModuleKey.RESIGNATION_EXIT -> stringResource(R.string.ess_mod_exit)
    EssModuleKey.HELP_SUPPORT -> stringResource(R.string.ess_mod_support)
}

@Composable
fun essSummaryCardLabel(key: EssSummaryCardKey): String = when (key) {
    EssSummaryCardKey.TODAY_ATTENDANCE -> stringResource(R.string.ess_card_today_att)
    EssSummaryCardKey.MONTHLY_ATTENDANCE -> stringResource(R.string.ess_card_month_att)
    EssSummaryCardKey.LEAVE_BALANCE -> stringResource(R.string.ess_card_leave_bal)
    EssSummaryCardKey.CURRENT_SHIFT -> stringResource(R.string.ess_card_shift)
    EssSummaryCardKey.PENDING_LEAVE -> stringResource(R.string.ess_card_pending_leave)
    EssSummaryCardKey.UPCOMING_HOLIDAYS -> stringResource(R.string.ess_card_holidays)
    EssSummaryCardKey.LATEST_SALARY_SLIP -> stringResource(R.string.ess_card_salary)
    EssSummaryCardKey.LOAN_OUTSTANDING -> stringResource(R.string.ess_card_loan)
    EssSummaryCardKey.PENDING_TASKS -> stringResource(R.string.ess_card_tasks)
    EssSummaryCardKey.NOTIFICATIONS -> stringResource(R.string.ess_card_notifications)
}

fun essModuleIcon(key: EssModuleKey): ImageVector = when (key) {
    EssModuleKey.MY_PROFILE -> Icons.Outlined.Person
    EssModuleKey.ATTENDANCE -> Icons.Outlined.CheckCircle
    EssModuleKey.LEAVE -> Icons.Outlined.CalendarMonth
    EssModuleKey.MY_SHIFT -> Icons.Outlined.Schedule
    EssModuleKey.DUTY_ROSTER -> Icons.Outlined.GridView
    EssModuleKey.OVERTIME -> Icons.Outlined.Schedule
    EssModuleKey.OUTDOOR_DUTY -> Icons.Outlined.LocationOn
    EssModuleKey.SALARY_SLIPS -> Icons.Outlined.ReceiptLong
    EssModuleKey.LOAN_ADVANCE -> Icons.Outlined.AccountBalanceWallet
    EssModuleKey.DOCUMENTS -> Icons.Outlined.Description
    EssModuleKey.NOTIFICATIONS -> Icons.Outlined.Notifications
    EssModuleKey.RESIGNATION_EXIT -> Icons.AutoMirrored.Outlined.ExitToApp
    EssModuleKey.HELP_SUPPORT -> Icons.Outlined.SupportAgent
}

fun essSummaryIcon(key: EssSummaryCardKey): ImageVector = when (key) {
    EssSummaryCardKey.TODAY_ATTENDANCE -> Icons.Outlined.CheckCircle
    EssSummaryCardKey.MONTHLY_ATTENDANCE -> Icons.Outlined.CalendarMonth
    EssSummaryCardKey.LEAVE_BALANCE -> Icons.Outlined.CalendarMonth
    EssSummaryCardKey.CURRENT_SHIFT -> Icons.Outlined.Schedule
    EssSummaryCardKey.PENDING_LEAVE -> Icons.Outlined.Info
    EssSummaryCardKey.UPCOMING_HOLIDAYS -> Icons.Outlined.CalendarMonth
    EssSummaryCardKey.LATEST_SALARY_SLIP -> Icons.Outlined.ReceiptLong
    EssSummaryCardKey.LOAN_OUTSTANDING -> Icons.Outlined.AccountBalanceWallet
    EssSummaryCardKey.PENDING_TASKS -> Icons.Outlined.WarningAmber
    EssSummaryCardKey.NOTIFICATIONS -> Icons.Outlined.Notifications
}
