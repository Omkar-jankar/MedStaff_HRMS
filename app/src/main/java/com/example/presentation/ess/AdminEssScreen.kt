package com.example.presentation.ess

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.EssAuditEntry
import com.example.models.EssConstants
import com.example.models.EssDashboardConfig
import com.example.models.EssEditableField
import com.example.models.EssFaqItem
import com.example.models.EssModuleKey
import com.example.models.EssSummaryCardKey
import com.example.models.HospitalAnnouncement
import com.example.models.ProfileUpdateRequest
import com.example.models.SupportRequest
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.repositories.EssCallerAccess
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import com.example.utils.DateTimeUtils
import java.util.UUID

@Composable
fun AdminEssScreen(
    access: EssCallerAccess,
    state: EssUiState,
    onSaveConfig: (EssDashboardConfig) -> Unit,
    onReviewProfileRequest: (requestId: String, approve: Boolean, remarks: String) -> Unit,
    onUpdateSupportRequest: (requestId: String, status: String, assignedDepartment: String, remarks: String) -> Unit,
    onCreateAnnouncement: (title: String, body: String, priority: String) -> Unit,
    onToggleAnnouncement: (id: String, active: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val availableTabs = remember(access) {
        buildList {
            if (access.canConfigureDashboard) add(0) // Config
            if (access.canManageProfileRequests) add(1) // Profile Req
            if (access.canManageSupport) add(2) // Support
            if (access.canManageAnnouncements) add(3) // Announcements
            add(4) // Audit
        }
    }
    var selectedTab by rememberSaveable(availableTabs) { mutableIntStateOf(availableTabs.firstOrNull() ?: 4) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("admin_ess_screen"),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_ess_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.ess_back))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ess_admin_action),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = NavyPrimary,
                        )
                        Text(
                            text = access.hospitalId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ScrollableTabRow(
                    selectedTabIndex = availableTabs.indexOf(selectedTab).coerceAtLeast(0),
                    edgePadding = 12.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    availableTabs.forEach { tabId ->
                        val (labelRes, tag) = when (tabId) {
                            0 -> R.string.ess_admin_tab_config to "ess_admin_tab_config"
                            1 -> R.string.ess_admin_tab_profile to "ess_admin_tab_profile"
                            2 -> R.string.ess_admin_tab_support to "ess_admin_tab_support"
                            3 -> R.string.ess_admin_tab_announce to "ess_admin_tab_announce"
                            else -> R.string.ess_admin_tab_audit to "ess_admin_tab_audit"
                        }
                        Tab(
                            selected = selectedTab == tabId,
                            onClick = { selectedTab = tabId },
                            text = { Text(stringResource(labelRes), maxLines = 1) },
                            modifier = Modifier.height(48.dp).testTag(tag),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (selectedTab) {
                0 -> AdminEssConfigTab(
                    config = state.config,
                    busy = state.busy,
                    onSaveConfig = onSaveConfig,
                )
                1 -> AdminEssProfileRequestsTab(
                    callerUid = access.uid,
                    requests = state.profileRequests,
                    busy = state.busy,
                    onReview = onReviewProfileRequest,
                )
                2 -> AdminEssSupportTab(
                    requests = state.supportRequests,
                    departments = state.departments.map { it.name },
                    busy = state.busy,
                    onUpdate = onUpdateSupportRequest,
                )
                3 -> AdminEssAnnouncementsTab(
                    announcements = state.announcements,
                    busy = state.busy,
                    onCreate = onCreateAnnouncement,
                    onToggle = onToggleAnnouncement,
                )
                else -> AdminEssAuditTab(entries = state.auditEntries)
            }
        }
    }
}

@Composable
private fun AdminEssConfigTab(
    config: EssDashboardConfig,
    busy: Boolean,
    onSaveConfig: (EssDashboardConfig) -> Unit,
) {
    var visibleCards by remember(config) { mutableStateOf(config.visibleCards.ifEmpty { EssSummaryCardKey.allKeys() }) }
    var cardOrder by remember(config) {
        val base = config.cardOrder.filter { EssSummaryCardKey.fromKey(it) != null }
        val rest = EssSummaryCardKey.allKeys().filter { it !in base }
        mutableStateOf(base + rest)
    }
    var disabledModules by remember(config) { mutableStateOf(config.disabledModules.toSet()) }
    var announcementsVisible by remember(config) { mutableStateOf(config.announcementsVisible) }
    var editableFields by remember(config) { mutableStateOf(config.editableProfileFields.toSet()) }
    var requireApproval by remember(config) { mutableStateOf(config.requireProfileApproval) }
    var hrContactName by remember(config) { mutableStateOf(config.hrContactName) }
    var supportEmail by remember(config) { mutableStateOf(config.supportEmail) }
    var supportPhone by remember(config) { mutableStateOf(config.supportPhone) }
    var supportHours by remember(config) { mutableStateOf(config.supportHours) }
    var faqs by remember(config) { mutableStateOf(config.faqs) }
    var showAddFaq by remember { mutableStateOf(false) }

    if (showAddFaq) {
        var q by remember { mutableStateOf("") }
        var a by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddFaq = false },
            title = { Text("Add FAQ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Question") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = a, onValueChange = { a = it }, label = { Text("Answer") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (q.trim().isNotEmpty() && a.trim().isNotEmpty()) {
                            faqs = faqs + EssFaqItem(
                                id = UUID.randomUUID().toString().take(12),
                                question = q.trim(),
                                answer = a.trim(),
                            )
                            showAddFaq = false
                        }
                    },
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddFaq = false }) { Text(stringResource(R.string.ess_cancel)) } },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp)
            .testTag("admin_ess_config_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Settings, contentDescription = null, tint = MedicalTeal)
                        Text("General ESS Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Show HR Announcements on Dashboard", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = announcementsVisible, onCheckedChange = { announcementsVisible = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Require HR Approval for Profile Updates", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = requireApproval, onCheckedChange = { requireApproval = it })
                    }
                    Text(stringResource(R.string.ess_spark_disclosure), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Summary Cards (Visibility & Order)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    cardOrder.forEachIndexed { idx, keyStr ->
                        val cardKey = EssSummaryCardKey.fromKey(keyStr) ?: return@forEachIndexed
                        val checked = keyStr in visibleCards
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    visibleCards = if (isChecked) {
                                        (visibleCards + keyStr).distinct()
                                    } else {
                                        visibleCards.filterNot { it == keyStr }
                                    }
                                },
                            )
                            Text(cardKey.defaultLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val m = cardOrder.toMutableList()
                                        val tmp = m[idx - 1]; m[idx - 1] = m[idx]; m[idx] = tmp
                                        cardOrder = m
                                    }
                                },
                                enabled = idx > 0,
                            ) {
                                Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                onClick = {
                                    if (idx < cardOrder.lastIndex) {
                                        val m = cardOrder.toMutableList()
                                        val tmp = m[idx + 1]; m[idx + 1] = m[idx]; m[idx] = tmp
                                        cardOrder = m
                                    }
                                },
                                enabled = idx < cardOrder.lastIndex,
                            ) {
                                Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                        if (idx < cardOrder.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    }
                }
            }
        }

        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Enabled Self-Service Modules", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    EssModuleKey.entries.forEach { mod ->
                        val enabled = mod.key !in disabledModules
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(mod.defaultLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(
                                checked = enabled,
                                onCheckedChange = { isOn ->
                                    disabledModules = if (isOn) disabledModules - mod.key else disabledModules + mod.key
                                },
                            )
                        }
                    }
                }
            }
        }

        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Editable Profile Fields", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Protected fields (${EssConstants.RESTRICTED_PROFILE_FIELDS.joinToString()}) are always locked.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    EssEditableField.entries.forEach { field ->
                        val on = field.name in editableFields
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = on,
                                onCheckedChange = { isOn ->
                                    editableFields = if (isOn) editableFields + field.name else editableFields - field.name
                                },
                            )
                            Text(field.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ess_support_contacts), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = hrContactName, onValueChange = { hrContactName = it }, label = { Text("HR Contact Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = supportEmail, onValueChange = { supportEmail = it }, label = { Text("Support Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = supportPhone, onValueChange = { supportPhone = it }, label = { Text("Support Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = supportHours, onValueChange = { supportHours = it }, label = { Text("Support Hours") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("FAQs (${faqs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { showAddFaq = true }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add FAQ")
                        }
                    }
                    faqs.forEach { faq ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(faq.question, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(faq.answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { faqs = faqs.filterNot { it.id == faq.id } }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Remove FAQ", tint = StatusErrorFg)
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    onSaveConfig(
                        config.copy(
                            visibleCards = visibleCards,
                            cardOrder = cardOrder,
                            disabledModules = disabledModules.toList(),
                            announcementsVisible = announcementsVisible,
                            editableProfileFields = editableFields.toList(),
                            requireProfileApproval = requireApproval,
                            hrContactName = hrContactName,
                            supportEmail = supportEmail,
                            supportPhone = supportPhone,
                            supportHours = supportHours,
                            faqs = faqs,
                        ),
                    )
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("admin_ess_save_config_button"),
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ess_save_config))
            }
        }
    }
}

@Composable
private fun AdminEssProfileRequestsTab(
    callerUid: String,
    requests: List<ProfileUpdateRequest>,
    busy: Boolean,
    onReview: (String, Boolean, String) -> Unit,
) {
    var reviewTarget by remember { mutableStateOf<Pair<ProfileUpdateRequest, Boolean>?>(null) }

    reviewTarget?.let { (req, approve) ->
        var remarks by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text(if (approve) "Approve Profile Update" else "Reject Profile Update") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${req.employeeName} (${req.employeeCode})", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = remarks,
                        onValueChange = { remarks = it },
                        label = { Text(if (approve) "Remarks (Optional)" else "Rejection Reason (Required)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("ess_review_remarks_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onReview(req.id, approve, remarks)
                        reviewTarget = null
                    },
                    enabled = approve || remarks.trim().length >= 3,
                ) { Text(if (approve) stringResource(R.string.ess_approve) else stringResource(R.string.ess_reject)) }
            },
            dismissButton = { TextButton(onClick = { reviewTarget = null }) { Text(stringResource(R.string.ess_cancel)) } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (requests.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        stringResource(R.string.ess_profile_empty_history),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        items(requests, key = { it.id }) { req ->
            val (bg, fg) = statusColors(req.status)
            val isSelf = req.employeeUserId == callerUid
            FoundationCard(modifier = Modifier.testTag("admin_ess_profile_req_${req.id}")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(req.employeeName.ifBlank { req.employeeCode }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(req.employeeCode, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPillCustom(label = req.status, containerColor = bg, contentColor = fg)
                    }
                    req.fieldChanges.forEach { (k, v) ->
                        val prev = req.previousValues[k].orEmpty()
                        Text("$k: ${prev.ifBlank { "—" }} → $v", style = MaterialTheme.typography.bodySmall)
                    }
                    if (req.reason.isNotBlank()) {
                        Text("Reason: ${req.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (req.reviewRemarks.isNotBlank()) {
                        Text("Review: ${req.reviewRemarks}", style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                    }
                    if (req.status == "PENDING") {
                        if (isSelf) {
                            Text(
                                "Self-approval blocked (SoD).",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusErrorFg,
                            )
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { reviewTarget = req to false },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.ess_reject))
                                }
                                Button(
                                    onClick = { reviewTarget = req to true },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.ess_approve))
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
private fun AdminEssSupportTab(
    requests: List<SupportRequest>,
    departments: List<String>,
    busy: Boolean,
    onUpdate: (String, String, String, String) -> Unit,
) {
    var editing by remember { mutableStateOf<SupportRequest?>(null) }
    val statuses = listOf("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED")

    editing?.let { req ->
        var status by remember(req) { mutableStateOf(req.status) }
        var dept by remember(req) { mutableStateOf(req.assignedDepartment.ifBlank { departments.firstOrNull().orEmpty() }) }
        var remarks by remember(req) { mutableStateOf(req.responseRemarks) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Update Support Request") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(req.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(req.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        statuses.take(2).forEach { st ->
                            OutlinedButton(
                                onClick = { status = st },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text(if (status == st) "● $st" else st, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        statuses.drop(2).forEach { st ->
                            OutlinedButton(
                                onClick = { status = st },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text(if (status == st) "● $st" else st, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Assigned Department") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Response Remarks") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdate(req.id, status, dept, remarks)
                        editing = null
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.ess_cancel)) } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (requests.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        stringResource(R.string.ess_support_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        items(requests, key = { it.id }) { req ->
            val (bg, fg) = statusColors(req.status)
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = MedicalTeal, modifier = Modifier.size(18.dp))
                            Text(req.subject, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        StatusPillCustom(label = req.status, containerColor = bg, contentColor = fg)
                    }
                    Text("${req.employeeName} (${req.employeeCode}) • ${req.category} • ${req.priority}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(req.description, style = MaterialTheme.typography.bodySmall)
                    if (req.responseRemarks.isNotBlank()) {
                        Text("Response: ${req.responseRemarks}", style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                    }
                    OutlinedButton(
                        onClick = { editing = req },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text("Update Status & Reply") }
                }
            }
        }
    }
}

@Composable
private fun AdminEssAnnouncementsTab(
    announcements: List<HospitalAnnouncement>,
    busy: Boolean,
    onCreate: (String, String, String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("NORMAL") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Campaign, contentDescription = null, tint = MedicalTeal)
                        Text(stringResource(R.string.ess_publish_announcement), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("ess_announcement_title_input"))
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("ess_announcement_body_input"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("NORMAL", "HIGH").forEach { p ->
                            OutlinedButton(onClick = { priority = p }, modifier = Modifier.weight(1f).height(48.dp)) {
                                Text(if (priority == p) "● $p" else p)
                            }
                        }
                    }
                    Button(
                        onClick = {
                            onCreate(title, body, priority)
                            title = ""
                            body = ""
                        },
                        enabled = !busy && title.trim().length >= 3 && body.trim().length >= 5,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ess_publish_announcement_button"),
                    ) {
                        Text(stringResource(R.string.ess_publish_announcement))
                    }
                }
            }
        }
        items(announcements, key = { it.id }) { ann ->
            FoundationCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(ann.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(ann.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${ann.priority} • ${DateTimeUtils.formatTimestamp(ann.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = ann.active, onCheckedChange = { onToggle(ann.id, it) })
                }
            }
        }
    }
}

@Composable
private fun AdminEssAuditTab(entries: List<EssAuditEntry>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (entries.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        "No ESS audit entries yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        items(entries, key = { it.id }) { e ->
            FoundationCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.History, contentDescription = null, tint = MedicalTeal, modifier = Modifier.size(16.dp))
                            Text(e.action, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = NavyPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(DateTimeUtils.formatTimestamp(e.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(e.summary, style = MaterialTheme.typography.bodySmall)
                    Text("Actor: ${e.actorUid.take(12)} • ${e.entityType}/${e.entityId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun statusColors(status: String) = when (status.uppercase()) {
    "APPROVED", "RESOLVED", "CLOSED" -> StatusVerifiedBg to StatusVerifiedFg
    "REJECTED", "CANCELLED" -> StatusErrorBg to StatusErrorFg
    else -> StatusWarningBg to StatusWarningFg
}
