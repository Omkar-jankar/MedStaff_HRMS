package com.example.presentation.notifications

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AnnouncementAudience
import com.example.models.AnnouncementFormInput
import com.example.models.AnnouncementPriority
import com.example.models.AnnouncementStatus
import com.example.models.HospitalAnnouncement
import com.example.models.NotificationCallerAccess
import com.example.models.NotificationCenterCategory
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAnnouncementsScreen(
    state: AdminAnnouncementsUiState,
    access: NotificationCallerAccess,
    onBack: () -> Unit,
    onOpenEssAdmin: (() -> Unit)? = null,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectTab: (AdminAnnouncementTab) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenEdit: (HospitalAnnouncement) -> Unit,
    onCloseEditor: () -> Unit,
    onSave: (AnnouncementFormInput) -> Unit,
    onChangeStatus: (HospitalAnnouncement, AnnouncementStatus) -> Unit,
    onDelete: (HospitalAnnouncement) -> Unit,
    onOpenReadReceipts: (HospitalAnnouncement) -> Unit,
    onCloseReadReceipts: () -> Unit,
    onDismissError: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var deleteCandidate by remember { mutableStateOf<HospitalAnnouncement?>(null) }

    if (state.editorOpen) {
        AnnouncementEditorDialog(
            editing = state.editingAnnouncement,
            departments = state.departments,
            employees = state.employees,
            busy = state.busy,
            onDismiss = onCloseEditor,
            onSubmit = onSave,
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.ntf_delete_confirm_title)) },
            text = { Text(stringResource(R.string.ntf_delete_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(target)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusErrorFg, contentColor = PureWhite),
                    modifier = Modifier.height(48.dp).testTag("ntf_confirm_delete_btn"),
                ) { Text(stringResource(R.string.ntf_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.ess_cancel))
                }
            },
        )
    }

    if (state.readReceiptsDialogOpen) {
        AlertDialog(
            onDismissRequest = onCloseReadReceipts,
            title = { Text("${stringResource(R.string.ntf_read_summary)}: ${state.readReceiptsForTitle}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                if (state.readReceiptsLoading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MedicalTeal)
                    }
                } else if (state.readReceipts.isEmpty()) {
                    Text(stringResource(R.string.ntf_read_summary_empty), style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${state.readReceipts.size} read", style = MaterialTheme.typography.labelLarge, color = MedicalTeal)
                        state.readReceipts.take(25).forEach { r ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(r.readerLabel.ifBlank { r.userId.take(10) }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                val ts = if (r.readAtEpochMs > 0L) SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(r.readAtEpochMs)) else "—"
                                Text(ts, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onCloseReadReceipts, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.ess_close))
                }
            },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("admin_announcements_screen"),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.ntf_admin_title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.ntf_admin_subtitle), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.ess_back))
                    }
                },
                actions = {
                    if (onOpenEssAdmin != null) {
                        IconButton(onClick = onOpenEssAdmin, modifier = Modifier.testTag("ntf_open_ess_admin_btn")) {
                            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.ntf_open_ess_admin))
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.ess_refresh))
                    }
                },
            )
        },
        floatingActionButton = {
            if (access.canManageAnnouncements) {
                FloatingActionButton(
                    onClick = onOpenCreate,
                    containerColor = NavyPrimary,
                    contentColor = PureWhite,
                    modifier = Modifier.testTag("ntf_create_fab"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.ntf_create_btn))
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val tabItems = state.filteredByTab()
            Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(NavyPrimary, NavySecondary, MedicalTeal)))
                        .padding(14.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        StatMini(stringResource(R.string.ntf_tab_published), state.publishedCount)
                        StatMini(stringResource(R.string.ntf_tab_drafts), state.draftCount)
                        StatMini(stringResource(R.string.ntf_tab_archived), state.archivedCount)
                    }
                }

                if (state.isOffline) {
                    BannerStrip(Icons.Rounded.CloudOff, stringResource(R.string.ntf_offline_banner), StatusWarningBg, StatusWarningFg, "ntf_offline_banner")
                }
                BannerStrip(Icons.Rounded.Info, stringResource(R.string.ntf_push_status_banner), StatusReadyBg, StatusReadyFg, "ntf_push_banner")

                state.error?.let { err ->
                    BannerStrip(Icons.Rounded.Info, err, StatusErrorBg, StatusErrorFg, "ntf_error_banner", onDismiss = onDismissError)
                }
                state.message?.let { msg ->
                    BannerStrip(Icons.Rounded.Info, msg, StatusVerifiedBg, StatusVerifiedFg, "ntf_message_banner", onDismiss = onDismissMessage)
                }

                val selectedIdx = when (state.selectedTab) {
                    AdminAnnouncementTab.PUBLISHED -> 0
                    AdminAnnouncementTab.DRAFTS -> 1
                    AdminAnnouncementTab.ARCHIVED -> 2
                }
                PrimaryTabRow(
                    selectedTabIndex = selectedIdx,
                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                ) {
                    Tab(
                        selected = selectedIdx == 0,
                        onClick = { onSelectTab(AdminAnnouncementTab.PUBLISHED) },
                        text = { Text("${stringResource(R.string.ntf_tab_published)} (${state.publishedCount})", maxLines = 1) },
                        modifier = Modifier.testTag("ntf_tab_published"),
                    )
                    Tab(
                        selected = selectedIdx == 1,
                        onClick = { onSelectTab(AdminAnnouncementTab.DRAFTS) },
                        text = { Text("${stringResource(R.string.ntf_tab_drafts)} (${state.draftCount})", maxLines = 1) },
                        modifier = Modifier.testTag("ntf_tab_drafts"),
                    )
                    Tab(
                        selected = selectedIdx == 2,
                        onClick = { onSelectTab(AdminAnnouncementTab.ARCHIVED) },
                        text = { Text("${stringResource(R.string.ntf_tab_archived)} (${state.archivedCount})", maxLines = 1) },
                        modifier = Modifier.testTag("ntf_tab_archived"),
                    )
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).testTag("ntf_admin_list"),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!access.canManageAnnouncements) {
                        item {
                            Text(
                                stringResource(R.string.ntf_no_manage_permission),
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarningFg,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                    if (state.loading && state.announcements.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = MedicalTeal)
                            }
                        }
                    } else if (tabItems.isEmpty()) {
                        item {
                            val emptyText = when (state.selectedTab) {
                                AdminAnnouncementTab.PUBLISHED -> stringResource(R.string.ntf_empty_published)
                                AdminAnnouncementTab.DRAFTS -> stringResource(R.string.ntf_empty_drafts)
                                AdminAnnouncementTab.ARCHIVED -> stringResource(R.string.ntf_empty_archived)
                            }
                            Card(modifier = Modifier.fillMaxWidth().testTag("ntf_admin_empty")) {
                                Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                            }
                        }
                    } else {
                        items(tabItems, key = { it.id }) { ann ->
                            AdminAnnouncementCard(
                                ann = ann,
                                canManage = access.canManageAnnouncements,
                                onEdit = { onOpenEdit(ann) },
                                onPublish = { onChangeStatus(ann, AnnouncementStatus.PUBLISHED) },
                                onArchive = { onChangeStatus(ann, AnnouncementStatus.ARCHIVED) },
                                onDeleteClick = { deleteCandidate = ann },
                                onReadSummary = { onOpenReadReceipts(ann) },
                            )
                        }
                    }
                    if (state.hasMore) {
                        item {
                            OutlinedButton(
                                onClick = onLoadMore,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) { Text(stringResource(R.string.ntf_load_more)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminAnnouncementCard(
    ann: HospitalAnnouncement,
    canManage: Boolean,
    onEdit: () -> Unit,
    onPublish: () -> Unit,
    onArchive: () -> Unit,
    onDeleteClick: () -> Unit,
    onReadSummary: () -> Unit,
) {
    val status = AnnouncementStatus.fromRaw(ann.status, ann.active)
    val priority = AnnouncementPriority.fromRaw(ann.priority)
    val audience = AnnouncementAudience.fromRaw(ann.targetAudience)
    val cat = NotificationCenterCategory.fromRaw(ann.category)
    val pBg = when (priority) {
        AnnouncementPriority.URGENT -> StatusErrorBg
        AnnouncementPriority.IMPORTANT -> StatusWarningBg
        AnnouncementPriority.NORMAL -> StatusReadyBg
    }
    val pFg = when (priority) {
        AnnouncementPriority.URGENT -> StatusErrorFg
        AnnouncementPriority.IMPORTANT -> StatusWarningFg
        AnnouncementPriority.NORMAL -> StatusReadyFg
    }
    val audText = when (audience) {
        AnnouncementAudience.ALL_EMPLOYEES -> stringResource(R.string.ntf_aud_all)
        AnnouncementAudience.DEPARTMENT -> ann.targetDepartmentName?.ifBlank { stringResource(R.string.ntf_aud_dept) } ?: stringResource(R.string.ntf_aud_dept)
        AnnouncementAudience.SELECTED_EMPLOYEES -> "${stringResource(R.string.ntf_aud_selected)} (${ann.targetEmployeeIds.size.coerceAtLeast(ann.targetUserIds.size)})"
        AnnouncementAudience.ADMIN_HR_ONLY -> stringResource(R.string.ntf_aud_admin_hr)
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("ntf_card_${ann.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Campaign, contentDescription = null, tint = pFg, modifier = Modifier.size(18.dp))
                    Surface(color = pBg, shape = RoundedCornerShape(8.dp)) {
                        Text(priority.label, color = pFg, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                        Text(cat.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                Text(audText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(ann.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(ann.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = buildList {
                val created = ann.createdAt?.toDate()?.time ?: 0L
                if (created > 0L) add(SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(created)))
                ann.expiryDateIso?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.ntf_expires_on, it)) }
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canManage) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = onEdit, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.ntf_edit))
                        }
                        if (status == AnnouncementStatus.PUBLISHED) {
                            TextButton(onClick = onReadSummary, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.ntf_read_summary))
                            }
                        }
                    }
                    Row {
                        if (status != AnnouncementStatus.PUBLISHED) {
                            IconButton(
                                onClick = onPublish,
                                modifier = Modifier.testTag("ntf_pub_${ann.id}"),
                            ) {
                                Icon(Icons.Rounded.Publish, contentDescription = stringResource(R.string.ntf_publish), tint = StatusVerifiedFg)
                            }
                        }
                        if (status == AnnouncementStatus.PUBLISHED) {
                            IconButton(
                                onClick = onArchive,
                                modifier = Modifier.testTag("ntf_arch_${ann.id}"),
                            ) {
                                Icon(Icons.Rounded.Archive, contentDescription = stringResource(R.string.ntf_archive), tint = StatusWarningFg)
                            }
                        } else {
                            IconButton(
                                onClick = onDeleteClick,
                                modifier = Modifier.testTag("ntf_del_${ann.id}"),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.ntf_delete), tint = StatusErrorFg)
                            }
                        }
                    }
                }
                if (status == AnnouncementStatus.PUBLISHED) {
                    Text(stringResource(R.string.ntf_archive_before_delete), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun StatMini(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = PureWhite)
        Text(label, style = MaterialTheme.typography.labelSmall, color = PureWhite.copy(alpha = 0.85f))
    }
}

@Composable
private fun BannerStrip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    tag: String,
    onDismiss: (() -> Unit)? = null,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .testTag(tag),
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = fg, modifier = Modifier.weight(1f))
            if (onDismiss != null) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.ess_close), color = fg) }
            }
        }
    }
}
