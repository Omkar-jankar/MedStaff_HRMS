package com.example.presentation.hr

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.models.AuditLog
import com.example.models.HrAccount
import com.example.models.HrAccountStatus
import com.example.models.HrFilter
import com.example.models.HrPermissionKey
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import com.example.utils.DateTimeUtils

@Composable
fun HrManagementScreen(
    hrAccountsState: UiState<List<HrAccount>>,
    filteredAccounts: List<HrAccount>,
    searchQuery: String,
    selectedFilter: HrFilter,
    pageLimit: Long,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (HrFilter) -> Unit,
    onCreateHrClicked: () -> Unit,
    onHrClicked: (HrAccount) -> Unit,
    onLoadMoreClicked: () -> Unit,
    onRetryClicked: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("hr_management_screen"),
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBackClicked,
                            modifier = Modifier.testTag("hr_list_back_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.hr_back),
                            )
                        }
                        Text(
                            text = stringResource(R.string.hr_mgmt_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Button(
                        onClick = onCreateHrClicked,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("hr_list_create_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.hr_create_short))
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.hr_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hr_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HrFilterChip(HrFilter.ALL, stringResource(R.string.hr_filter_all), selectedFilter, onFilterSelected)
                    HrFilterChip(HrFilter.ACTIVE, stringResource(R.string.hr_filter_active), selectedFilter, onFilterSelected)
                    HrFilterChip(HrFilter.INACTIVE, stringResource(R.string.hr_filter_inactive), selectedFilter, onFilterSelected)
                    HrFilterChip(HrFilter.PENDING_BACKEND, stringResource(R.string.hr_filter_pending), selectedFilter, onFilterSelected)
                }
            }

            when (hrAccountsState) {
                is UiState.Loading -> item {
                    FoundationCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.hr_loading))
                        }
                    }
                }
                is UiState.Error -> item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(hrAccountsState.message, color = MaterialTheme.colorScheme.error)
                            OutlinedButton(onClick = onRetryClicked, modifier = Modifier.height(48.dp)) {
                                Text(stringResource(R.string.sa_refresh_button))
                            }
                        }
                    }
                }
                is UiState.Success -> {
                    if (filteredAccounts.isEmpty()) {
                        item {
                            FoundationCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.hr_empty_list),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = stringResource(R.string.hr_empty_list_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredAccounts, key = { it.id.ifBlank { it.hrUserId } }) { hr ->
                            HrAccountListCard(hr = hr, onClick = { onHrClicked(hr) })
                        }
                        if (hrAccountsState.data.size.toLong() >= pageLimit && pageLimit < 200L) {
                            item {
                                OutlinedButton(
                                    onClick = onLoadMoreClicked,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("hr_load_more_button"),
                                ) {
                                    Text(stringResource(R.string.hr_load_more))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HrFilterChip(
    filter: HrFilter,
    label: String,
    selected: HrFilter,
    onSelect: (HrFilter) -> Unit,
) {
    FilterChip(
        selected = selected == filter,
        onClick = { onSelect(filter) },
        label = { Text(label) },
        modifier = Modifier.testTag("hr_filter_chip_${filter.name.lowercase()}"),
    )
}

@Composable
private fun HrAccountListCard(
    hr: HrAccount,
    onClick: () -> Unit,
) {
    val (bg, fg, label) = hrStatusBadge(hr)
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("hr_account_card_${hr.hrUserId}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = hr.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = hr.hrUserId,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                StatusPillCustom(label = label, containerColor = bg, contentColor = fg)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = hr.mobileNormalized.ifBlank { hr.mobileRaw },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${hr.parsedPermissions().enabledCount()}/${HrPermissionKey.entries.size} perms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = hr.emailLower,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hr.department.isNullOrBlank() || !hr.designation.isNullOrBlank()) {
                Text(
                    text = listOfNotNull(hr.department?.takeIf { it.isNotBlank() }, hr.designation?.takeIf { it.isNotBlank() })
                        .joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun HrProfileScreen(
    hr: HrAccount?,
    isBusy: Boolean,
    onEditClicked: (HrAccount) -> Unit,
    onPermissionsClicked: (HrAccount) -> Unit,
    onActivityHistoryClicked: (String) -> Unit,
    onToggleActiveRequested: (hrId: String, targetActive: Boolean, reason: String) -> Unit,
    onResetPasswordRequested: (String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showStatusConfirm by remember { mutableStateOf(false) }
    var statusReason by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }

    if (hr == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val isCurrentlyActive = hr.active && hr.parsedStatus() == HrAccountStatus.ACTIVE
    val targetActive = !isCurrentlyActive

    if (showStatusConfirm) {
        AlertDialog(
            onDismissRequest = { showStatusConfirm = false },
            title = {
                Text(
                    stringResource(
                        if (targetActive) R.string.hr_activate_confirm_title else R.string.hr_deactivate_confirm_title,
                    ),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(
                            if (targetActive) R.string.hr_activate_confirm_desc else R.string.hr_deactivate_confirm_desc,
                            hr.fullName,
                        ),
                    )
                    OutlinedTextField(
                        value = statusReason,
                        onValueChange = { statusReason = it },
                        label = { Text(stringResource(R.string.hr_reason_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStatusConfirm = false
                        onToggleActiveRequested(hr.id, targetActive, statusReason)
                        statusReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.testTag("hr_confirm_status_change_button"),
                ) {
                    Text(stringResource(if (targetActive) R.string.hr_activate_action else R.string.hr_deactivate_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStatusConfirm = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(R.string.hr_reset_pw_title)) },
            text = { Text(stringResource(R.string.hr_reset_pw_desc, hr.emailLower)) },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetPasswordRequested(hr.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.testTag("hr_confirm_reset_button"),
                ) {
                    Text(stringResource(R.string.hr_reset_pw_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    val (bg, fg, statusLabel) = hrStatusBadge(hr)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("hr_profile_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("hr_profile_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hr_back))
                    }
                    Text(
                        text = stringResource(R.string.hr_profile_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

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
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = PureWhite, modifier = Modifier.size(28.dp))
                            StatusPillCustom(label = statusLabel, containerColor = bg, contentColor = fg)
                        }
                        Text(hr.fullName, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(
                            hr.hrUserId,
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                            color = PureWhite.copy(alpha = 0.9f),
                        )
                    }
                }
            }

            if (hr.parsedStatus() == HrAccountStatus.PENDING_BACKEND) {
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
                                text = stringResource(R.string.hr_pending_backend_notice),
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
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ProfileRow(Icons.Outlined.Phone, stringResource(R.string.hr_field_mobile), hr.mobileNormalized.ifBlank { hr.mobileRaw })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ProfileRow(Icons.Outlined.Email, stringResource(R.string.hr_field_email), hr.emailLower)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ProfileRow(Icons.Outlined.Badge, stringResource(R.string.hr_field_department), hr.department?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ProfileRow(Icons.Outlined.Person, stringResource(R.string.hr_field_designation), hr.designation?.takeIf { it.isNotBlank() } ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ProfileRow(Icons.Outlined.History, stringResource(R.string.hr_field_joining_date), hr.joiningDateIso)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        ProfileRow(
                            Icons.Outlined.Shield,
                            stringResource(R.string.hr_permissions_title),
                            "${hr.parsedPermissions().enabledCount()} / ${HrPermissionKey.entries.size} enabled",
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
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { onPermissionsClicked(hr) },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("hr_profile_permissions_button"),
                        ) {
                            Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.hr_manage_permissions_action))
                        }
                        OutlinedButton(
                            onClick = { onEditClicked(hr) },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("hr_profile_edit_button"),
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.hr_edit_action))
                        }
                        OutlinedButton(
                            onClick = { onActivityHistoryClicked(hr.id) },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("hr_profile_history_button"),
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.hr_view_history_action))
                        }
                        OutlinedButton(
                            onClick = { showResetConfirm = true },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("hr_profile_reset_pw_button"),
                        ) {
                            Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.hr_reset_pw_action))
                        }
                        OutlinedButton(
                            onClick = { showStatusConfirm = true },
                            enabled = !isBusy && (isCurrentlyActive || !hr.authUid.isNullOrBlank()),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("hr_profile_toggle_status_button"),
                        ) {
                            Icon(
                                if (targetActive) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(if (targetActive) R.string.hr_activate_action else R.string.hr_deactivate_action))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HrActivityHistoryScreen(
    hrName: String,
    logsState: UiState<List<AuditLog>>,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("hr_activity_history_screen"),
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
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("hr_history_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hr_back))
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.hr_history_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (hrName.isNotBlank()) {
                            Text(
                                text = hrName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.hr_immutable_audit_note))
            }

            when (logsState) {
                is UiState.Loading -> item {
                    FoundationCard {
                        Row(modifier = Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.hr_loading))
                        }
                    }
                }
                is UiState.Error -> item {
                    FoundationCard {
                        Text(logsState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                    }
                }
                is UiState.Success -> {
                    if (logsState.data.isEmpty()) {
                        item {
                            FoundationCard {
                                Text(
                                    text = stringResource(R.string.hr_history_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    } else {
                        items(logsState.data, key = { it.id.ifBlank { it.clientOperationId } }) { log ->
                            FoundationCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = log.action,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = DateTimeUtils.formatTimestamp(log.createdAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = log.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

internal fun hrStatusBadge(hr: HrAccount): Triple<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color, String> =
    when (hr.parsedStatus()) {
        HrAccountStatus.ACTIVE -> if (hr.active) {
            Triple(StatusVerifiedBg, StatusVerifiedFg, "ACTIVE")
        } else {
            Triple(StatusErrorBg, StatusErrorFg, "INACTIVE")
        }
        HrAccountStatus.INACTIVE -> Triple(StatusErrorBg, StatusErrorFg, "INACTIVE")
        HrAccountStatus.PENDING_BACKEND -> Triple(StatusWarningBg, StatusWarningFg, "PENDING_BACKEND")
        HrAccountStatus.RESET_REQUIRED -> Triple(StatusWarningBg, StatusWarningFg, "RESET_REQUIRED")
    }
