package com.example.presentation.ess

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.EssModuleKey
import com.example.models.EssNotificationFilter
import com.example.models.EssNotificationItem
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EssNotificationsContent(
    state: EssUiState,
    onSelectFilter: (EssNotificationFilter) -> Unit,
    onMarkRead: (EssNotificationItem) -> Unit,
    onMarkAllRead: () -> Unit,
    onNavigateModule: (EssModuleKey) -> Unit,
) {
    var selectedItem by remember { mutableStateOf<EssNotificationItem?>(null) }

    val filtered = state.notifications.filter { item ->
        when (state.selectedNotificationFilter) {
            EssNotificationFilter.ALL -> true
            EssNotificationFilter.HR_ANNOUNCEMENTS -> item.isAnnouncement || item.categoryKey == "HR_ANNOUNCEMENTS"
            else -> item.categoryKey.contains(state.selectedNotificationFilter.key)
        }
    }

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            title = { Text(item.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPillCustom(
                        label = item.categoryLabel,
                        containerColor = MedicalTealContainer,
                        contentColor = OnMedicalTealContainer,
                    )
                    Text(item.body, style = MaterialTheme.typography.bodyMedium)
                    if (item.createdAtEpochMs > 0L) {
                        Text(
                            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(item.createdAtEpochMs)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                    ) { Text("Open ${essModuleLabel(target)}") }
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .testTag("ess_notifications_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.ess_notifications_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (state.notifications.any { !it.read }) {
                    OutlinedButton(
                        onClick = onMarkAllRead,
                        modifier = Modifier.height(48.dp).testTag("ess_mark_all_read_btn"),
                    ) { Text(stringResource(R.string.ess_mark_all_read)) }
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
                    Text(stringResource(R.string.ess_push_note), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(EssNotificationFilter.entries) { filter ->
                    FilterChip(
                        selected = state.selectedNotificationFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = { Text(filter.label) },
                        modifier = Modifier.height(48.dp),
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        stringResource(R.string.ess_notifications_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                FoundationCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (!item.read) onMarkRead(item)
                            selectedItem = item
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = if (item.isAnnouncement) Icons.Outlined.Campaign else Icons.Outlined.Notifications,
                            contentDescription = null,
                            tint = if (item.read) MaterialTheme.colorScheme.onSurfaceVariant else MedicalTeal,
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
                            Text(
                                buildString {
                                    append(item.categoryLabel)
                                    if (item.createdAtEpochMs > 0L) {
                                        append(" • ")
                                        append(SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(item.createdAtEpochMs)))
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
