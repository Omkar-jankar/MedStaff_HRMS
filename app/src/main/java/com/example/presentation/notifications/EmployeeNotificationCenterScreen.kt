package com.example.presentation.notifications

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AnnouncementPriority
import com.example.models.EssModuleKey
import com.example.models.NotificationCenterCategory
import com.example.models.NotificationDeduplicationHelper
import com.example.models.NotificationSortOrder
import com.example.models.UnifiedNotificationItem
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeNotificationCenterContent(
    state: EmployeeNotificationCenterState,
    onRefresh: () -> Unit,
    onSelectCategory: (NotificationCenterCategory) -> Unit,
    onSetUnreadOnly: (Boolean) -> Unit,
    onSelectSortOrder: (NotificationSortOrder) -> Unit,
    onMarkRead: (UnifiedNotificationItem) -> Unit,
    onMarkAllRead: () -> Unit,
    onNavigateModule: (EssModuleKey) -> Unit,
    onDismissError: () -> Unit = {},
) {
    var selectedItem by remember { mutableStateOf<UnifiedNotificationItem?>(null) }

    val filtered = remember(state.items, state.selectedCategory, state.unreadOnly, state.sortOrder) {
        NotificationDeduplicationHelper.filterAndSort(
            items = state.items,
            category = state.selectedCategory,
            unreadOnly = state.unreadOnly,
            sortOrder = state.sortOrder,
        )
    }

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            title = { Text(item.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val (pBg, pFg) = priorityColors(item.priority)
                        StatusPillCustom(label = item.priority.label, containerColor = pBg, contentColor = pFg)
                        StatusPillCustom(label = item.category.label, containerColor = MedicalTealContainer, contentColor = OnMedicalTealContainer)
                    }
                    Text(item.body, style = MaterialTheme.typography.bodyMedium)
                    val meta = buildList {
                        if (item.createdAtEpochMs > 0L) {
                            add(SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(item.createdAtEpochMs)))
                        }
                        item.expiryDateIso?.takeIf { it.isNotBlank() }?.let {
                            add(stringResource(R.string.ntf_expires_on, it))
                        }
                    }.joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                val target = item.targetModule
                if (target != null && target != EssModuleKey.NOTIFICATIONS) {
                    Button(
                        onClick = {
                            selectedItem = null
                            onNavigateModule(target)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.height(48.dp),
                    ) { Text(target.defaultLabel) }
                } else {
                    TextButton(onClick = { selectedItem = null }, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.ess_close))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedItem = null }, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.ess_close))
                }
            },
        )
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize().testTag("ess_notifications_screen"),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.ntf_emp_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.ntf_emp_unread_count, state.unreadCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.unreadCount > 0) MedicalTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("ntf_unread_count_label"),
                        )
                    }
                    if (state.unreadCount > 0) {
                        OutlinedButton(
                            onClick = onMarkAllRead,
                            modifier = Modifier.height(48.dp).testTag("ess_mark_all_read_btn"),
                        ) { Text(stringResource(R.string.ntf_mark_all_read)) }
                    }
                }
            }

            if (state.isOffline) {
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StatusWarningBg,
                        modifier = Modifier.fillMaxWidth().testTag("ntf_emp_offline_banner"),
                    ) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.ntf_offline_banner), style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                        }
                    }
                }
            }

            state.error?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StatusErrorBg,
                        modifier = Modifier.fillMaxWidth().testTag("ntf_emp_error_banner"),
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(err, style = MaterialTheme.typography.labelSmall, color = StatusErrorFg, modifier = Modifier.weight(1f))
                            TextButton(onClick = onDismissError) { Text(stringResource(R.string.ess_close), color = StatusErrorFg) }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = MedicalTeal, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.ntf_push_status_banner), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !state.unreadOnly,
                        onClick = { onSetUnreadOnly(false) },
                        label = { Text(stringResource(R.string.ntf_filter_all)) },
                        modifier = Modifier.height(48.dp),
                    )
                    FilterChip(
                        selected = state.unreadOnly,
                        onClick = { onSetUnreadOnly(true) },
                        label = { Text("${stringResource(R.string.ntf_filter_unread)} (${state.unreadCount})") },
                        modifier = Modifier.height(48.dp).testTag("ntf_filter_unread_chip"),
                    )
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NotificationSortOrder.entries) { order ->
                        val label = when (order) {
                            NotificationSortOrder.NEWEST_FIRST -> stringResource(R.string.ntf_sort_newest)
                            NotificationSortOrder.OLDEST_FIRST -> stringResource(R.string.ntf_sort_oldest)
                            NotificationSortOrder.PRIORITY_FIRST -> stringResource(R.string.ntf_sort_priority)
                        }
                        FilterChip(
                            selected = state.sortOrder == order,
                            onClick = { onSelectSortOrder(order) },
                            label = { Text(label) },
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(NotificationCenterCategory.entries) { cat ->
                        FilterChip(
                            selected = state.selectedCategory == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat.label) },
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }
            }

            if (state.loading && state.items.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MedicalTeal)
                    }
                }
            } else if (filtered.isEmpty()) {
                item {
                    FoundationCard {
                        Text(
                            stringResource(R.string.ntf_emp_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp).testTag("ntf_emp_empty"),
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    val (pBg, pFg) = priorityColors(item.priority)
                    FoundationCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!item.read) onMarkRead(item)
                                selectedItem = item
                            }
                            .testTag("ntf_item_${item.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = if (item.isAnnouncement) Icons.Outlined.Campaign else Icons.Outlined.Notifications,
                                contentDescription = null,
                                tint = if (item.read) MaterialTheme.colorScheme.onSurfaceVariant else pFg,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (item.read) FontWeight.Normal else FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!item.read) {
                                        StatusPillCustom(label = "NEW", containerColor = MedicalTealContainer, contentColor = OnMedicalTealContainer)
                                    }
                                }
                                Text(item.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (item.priority != AnnouncementPriority.NORMAL) {
                                        StatusPillCustom(label = item.priority.label, containerColor = pBg, contentColor = pFg)
                                    }
                                    val meta = buildString {
                                        append(item.category.label)
                                        if (item.createdAtEpochMs > 0L) {
                                            append(" • ")
                                            append(SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(item.createdAtEpochMs)))
                                        }
                                        if (item.pendingReadSync) {
                                            append(" • ")
                                            append(stringResource(R.string.ntf_pending_sync))
                                        }
                                    }
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun priorityColors(priority: AnnouncementPriority) = when (priority) {
    AnnouncementPriority.URGENT -> StatusErrorBg to StatusErrorFg
    AnnouncementPriority.IMPORTANT -> StatusWarningBg to StatusWarningFg
    AnnouncementPriority.NORMAL -> StatusReadyBg to StatusReadyFg
}
