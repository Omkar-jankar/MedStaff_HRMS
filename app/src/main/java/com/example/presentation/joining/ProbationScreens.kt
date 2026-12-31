package com.example.presentation.joining

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.domain.usecase.JoiningProbationPolicy
import com.example.models.EmployeeDocument
import com.example.models.ProbationConfirmationEntry
import com.example.models.ProbationConfirmationInput
import com.example.models.ProbationExtensionEntry
import com.example.models.ProbationExtensionInput
import com.example.models.ProbationPolicy
import com.example.models.ProbationRecord
import com.example.models.ProbationReviewEntry
import com.example.models.ProbationReviewInput
import com.example.models.ProbationReviewOutcome
import com.example.models.ProbationStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgDetailRow
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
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
fun ProbationPolicyScreen(
    policy: ProbationPolicy,
    isBusy: Boolean,
    onSave: (ProbationPolicy) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var applicable by remember(policy) { mutableStateOf(policy.probationApplicable) }
    var defaultMonths by remember(policy) { mutableStateOf(policy.defaultDurationMonths.toString()) }
    var maxExtMonths by remember(policy) { mutableStateOf(policy.maxExtensionMonths.toString()) }
    var maxExtCount by remember(policy) { mutableStateOf(policy.maxExtensionCount.toString()) }
    var reminderDays by remember(policy) { mutableStateOf(policy.reminderDaysBeforeConfirmation.toString()) }
    var reviewRequired by remember(policy) { mutableStateOf(policy.reviewRequiredBeforeConfirmation) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(modifier = modifier.fillMaxSize().testTag("probation_policy_screen"), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back)) }
                    Text(stringResource(R.string.jp_policy_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.jp_probation_applicable_label))
                            Switch(checked = applicable, onCheckedChange = { applicable = it })
                        }
                        OutlinedTextField(value = defaultMonths, onValueChange = { defaultMonths = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.jp_policy_default_months)) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("jp_policy_default_months_input"))
                        OutlinedTextField(value = maxExtMonths, onValueChange = { maxExtMonths = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.jp_policy_max_ext_months)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = maxExtCount, onValueChange = { maxExtCount = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.jp_policy_max_ext_count)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = reminderDays, onValueChange = { reminderDays = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.jp_policy_reminder_days)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.jp_policy_review_required), modifier = Modifier.weight(1f))
                            Switch(checked = reviewRequired, onCheckedChange = { reviewRequired = it })
                        }
                        errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Button(
                            onClick = {
                                val draft = policy.copy(
                                    probationApplicable = applicable,
                                    defaultDurationMonths = defaultMonths.toIntOrNull() ?: -1,
                                    maxExtensionMonths = maxExtMonths.toIntOrNull() ?: -1,
                                    maxExtensionCount = maxExtCount.toIntOrNull() ?: -1,
                                    reminderDaysBeforeConfirmation = reminderDays.toIntOrNull() ?: -1,
                                    reviewRequiredBeforeConfirmation = reviewRequired,
                                )
                                val check = JoiningProbationPolicy.validateProbationPolicy(draft)
                                if (!check.isValid) {
                                    errorMsg = check.error
                                    return@Button
                                }
                                onSave(draft)
                            },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("jp_policy_save_button"),
                        ) {
                            Text(stringResource(R.string.org_save_changes))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProbationDetailScreen(
    record: ProbationRecord,
    policy: ProbationPolicy,
    reviewsState: UiState<List<ProbationReviewEntry>>,
    extensionsState: UiState<List<ProbationExtensionEntry>>,
    confirmationsState: UiState<List<ProbationConfirmationEntry>>,
    employeeDocuments: List<EmployeeDocument>,
    canManage: Boolean,
    isBusy: Boolean,
    onSubmitReview: (ProbationReviewInput) -> Unit,
    onSubmitExtension: (ProbationExtensionInput) -> Unit,
    onSubmitConfirmation: (ProbationConfirmationInput) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val isDue = JoiningProbationPolicy.isConfirmationDue(record, todayIso)
    val status = record.parsedStatus()

    var showReviewDialog by remember { mutableStateOf(false) }
    var showExtendDialog by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    if (showReviewDialog) {
        var reviewDate by remember { mutableStateOf(todayIso) }
        var outcome by remember { mutableStateOf(ProbationReviewOutcome.RECOMMEND_CONFIRMATION) }
        var remarks by remember { mutableStateOf("") }
        var nextReview by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showReviewDialog = false },
            title = { Text(stringResource(R.string.jp_review_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = reviewDate, onValueChange = { reviewDate = it }, label = { Text(stringResource(R.string.jp_review_date_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProbationReviewOutcome.entries.forEach { o ->
                            FilterChip(selected = outcome == o, onClick = { outcome = o }, label = { Text(o.label) })
                        }
                    }
                    OutlinedTextField(value = remarks, onValueChange = { remarks = it; err = null }, label = { Text(stringResource(R.string.jp_remarks_label)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nextReview, onValueChange = { nextReview = it }, label = { Text(stringResource(R.string.jp_next_review_date_label)) }, placeholder = { Text("YYYY-MM-DD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = ProbationReviewInput(reviewDate.trim(), outcome, remarks.trim(), nextReview.trim())
                        val check = JoiningProbationPolicy.validateProbationReview(record, input)
                        if (!check.isValid) { err = check.error; return@Button }
                        showReviewDialog = false
                        onSubmitReview(input)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                ) { Text(stringResource(R.string.jp_record_review_action)) }
            },
            dismissButton = { TextButton(onClick = { showReviewDialog = false }) { Text(stringResource(R.string.sa_cancel)) } },
        )
    }

    if (showExtendDialog) {
        var monthsStr by remember { mutableStateOf("1") }
        var extStart by remember { mutableStateOf(record.currentExpectedConfirmationDateIso.ifBlank { todayIso }) }
        var approvalDate by remember { mutableStateOf(todayIso) }
        var reason by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        val previewNewDate = remember(monthsStr, extStart, record) {
            monthsStr.toIntOrNull()?.takeIf { it > 0 }?.let {
                JoiningProbationPolicy.computeNewExpectedConfirmationAfterExtension(record, extStart, it)
            }
        }
        AlertDialog(
            onDismissRequest = { showExtendDialog = false },
            title = { Text(stringResource(R.string.jp_extend_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Policy: max ${policy.maxExtensionCount} ext / ${policy.maxExtensionMonths}m total (used ${record.extensionCount} / ${record.totalExtensionMonths}m).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(value = monthsStr, onValueChange = { monthsStr = it.filter(Char::isDigit); err = null }, label = { Text(stringResource(R.string.jp_ext_duration_months_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = extStart, onValueChange = { extStart = it; err = null }, label = { Text(stringResource(R.string.jp_ext_start_date_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = approvalDate, onValueChange = { approvalDate = it }, label = { Text(stringResource(R.string.jp_approval_date_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    previewNewDate?.let { Text("New Expected Confirm: $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    OutlinedTextField(value = reason, onValueChange = { reason = it; err = null }, label = { Text(stringResource(R.string.jp_ext_reason_label)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = ProbationExtensionInput(monthsStr.toIntOrNull() ?: 0, extStart.trim(), reason.trim(), "", approvalDate.trim())
                        val check = JoiningProbationPolicy.validateProbationExtension(record, policy, input)
                        if (!check.isValid) { err = check.error; return@Button }
                        showExtendDialog = false
                        onSubmitExtension(input)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                ) { Text(stringResource(R.string.jp_extend_action)) }
            },
            dismissButton = { TextButton(onClick = { showExtendDialog = false }) { Text(stringResource(R.string.sa_cancel)) } },
        )
    }

    if (showConfirmDialog) {
        var confirmDate by remember { mutableStateOf(todayIso) }
        var remarks by remember { mutableStateOf("") }
        var selectedDoc by remember { mutableStateOf<EmployeeDocument?>(null) }
        var err by remember { mutableStateOf<String?>(null) }
        val hasReview = (reviewsState as? UiState.Success)?.data?.isNotEmpty() == true
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text(stringResource(R.string.jp_confirm_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = confirmDate, onValueChange = { confirmDate = it; err = null }, label = { Text(stringResource(R.string.jp_confirm_date_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remarks, onValueChange = { remarks = it; err = null }, label = { Text(stringResource(R.string.jp_remarks_label)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    if (employeeDocuments.isNotEmpty()) {
                        Text(stringResource(R.string.jp_confirmation_letter_ref_label), style = MaterialTheme.typography.labelSmall)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = selectedDoc == null, onClick = { selectedDoc = null }, label = { Text("None") })
                            employeeDocuments.take(6).forEach { doc ->
                                FilterChip(selected = selectedDoc?.id == doc.id, onClick = { selectedDoc = doc }, label = { Text(doc.title.take(18)) })
                            }
                        }
                    }
                    Surface(color = StatusWarningBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.jp_no_fake_letter_note), style = MaterialTheme.typography.labelSmall, color = StatusWarningFg, modifier = Modifier.padding(8.dp))
                    }
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = ProbationConfirmationInput(
                            confirmationDateIso = confirmDate.trim(),
                            remarks = remarks.trim(),
                            confirmationLetterDocumentId = selectedDoc?.id.orEmpty(),
                            confirmationLetterTitle = selectedDoc?.title.orEmpty(),
                        )
                        val check = JoiningProbationPolicy.validateConfirmation(record, policy, input, hasReview)
                        if (!check.isValid) { err = check.error; return@Button }
                        showConfirmDialog = false
                        onSubmitConfirmation(input)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                ) { Text(stringResource(R.string.jp_confirm_employee_action)) }
            },
            dismissButton = { TextButton(onClick = { showConfirmDialog = false }) { Text(stringResource(R.string.sa_cancel)) } },
        )
    }

    val (bg, fg) = when {
        status == ProbationStatus.CONFIRMED -> StatusVerifiedBg to StatusVerifiedFg
        isDue || status == ProbationStatus.CONFIRMATION_DUE -> StatusErrorBg to StatusErrorFg
        status == ProbationStatus.EXTENDED -> StatusWarningBg to StatusWarningFg
        else -> StatusVerifiedBg to StatusVerifiedFg
    }

    Box(modifier = modifier.fillMaxSize().testTag("probation_detail_screen"), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp).testTag("probation_detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back)) }
                    Text(stringResource(R.string.jp_probation_detail_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = NavyPrimary, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(record.employeeName, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                            StatusPillCustom(
                                label = if (isDue && !record.isConfirmed()) ProbationStatus.CONFIRMATION_DUE.label else status.label,
                                containerColor = bg,
                                contentColor = fg,
                            )
                        }
                        Text(record.employeeCode, style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono), color = PureWhite.copy(alpha = 0.85f))
                        if (isDue && !record.isConfirmed()) {
                            Text(stringResource(R.string.jp_no_auto_confirm_note), style = MaterialTheme.typography.labelSmall, color = PureWhite.copy(alpha = 0.9f))
                        }
                    }
                }
            }
            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrgDetailRow(stringResource(R.string.jp_prob_start_label), record.probationStartDateIso.ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_prob_orig_duration_label), "${record.originalDurationMonths} months")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_prob_orig_confirm_label), record.expectedConfirmationDateIso.ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_prob_curr_confirm_label), record.currentExpectedConfirmationDateIso.ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_prob_ext_count_label), "${record.extensionCount} / ${policy.maxExtensionCount} (${record.totalExtensionMonths}m total)")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_prob_last_review_label), record.lastReviewDateIso ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.jp_prob_final_confirm_label), record.finalConfirmationDateIso ?: "—")
                        record.confirmationLetterTitle?.let {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            OrgDetailRow(stringResource(R.string.jp_confirmation_letter_ref_label), it)
                        }
                    }
                }
            }

            if (canManage && !record.isConfirmed() && status != ProbationStatus.NOT_APPLICABLE) {
                item {
                    FoundationCard {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showConfirmDialog = true },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("jp_confirm_employee_button"),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.jp_confirm_employee_action))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showReviewDialog = true },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("jp_review_button"),
                                ) {
                                    Icon(Icons.Outlined.RateReview, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.jp_record_review_action))
                                }
                                OutlinedButton(
                                    onClick = { showExtendDialog = true },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("jp_extend_button"),
                                ) {
                                    Icon(Icons.Outlined.Update, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.jp_extend_action))
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.jp_review_history_title)) }
            item {
                HistorySectionCard(
                    items = (reviewsState as? UiState.Success)?.data.orEmpty(),
                    emptyText = stringResource(R.string.org_no_activity),
                ) { rev ->
                    Text("${rev.reviewDateIso} • ${rev.parsedOutcome().label}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(rev.remarks, style = MaterialTheme.typography.bodySmall)
                    Text("By ${rev.reviewerLabel} (${rev.reviewerRole})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item { SectionHeader(title = stringResource(R.string.jp_extension_history_title)) }
            item {
                HistorySectionCard(
                    items = (extensionsState as? UiState.Success)?.data.orEmpty(),
                    emptyText = stringResource(R.string.org_no_activity),
                ) { ext ->
                    Text("Ext #${ext.extensionNumber}: +${ext.extensionDurationMonths}m → ${ext.newExpectedConfirmationDateIso}", style = MaterialTheme.typography.labelLarge, color = StatusWarningFg)
                    Text("Reason: ${ext.reason}", style = MaterialTheme.typography.bodySmall)
                    Text("Approved ${ext.approvalDateIso} by ${ext.approvedByLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item { SectionHeader(title = stringResource(R.string.jp_confirmation_history_title)) }
            item {
                HistorySectionCard(
                    items = (confirmationsState as? UiState.Success)?.data.orEmpty(),
                    emptyText = stringResource(R.string.org_no_activity),
                ) { conf ->
                    Text("Confirmed ${conf.confirmationDateIso}", style = MaterialTheme.typography.labelLarge, color = StatusVerifiedFg)
                    Text(conf.remarks, style = MaterialTheme.typography.bodySmall)
                    conf.confirmationLetterTitle?.let { Text("Letter Ref: $it", style = MaterialTheme.typography.labelSmall) }
                    Text("By ${conf.confirmedByLabel} (${conf.confirmedByRole})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun <T> HistorySectionCard(
    items: List<T>,
    emptyText: String,
    rowContent: @Composable (T) -> Unit,
) {
    FoundationCard {
        if (items.isEmpty()) {
            Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEachIndexed { idx, item ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { rowContent(item) }
                }
            }
        }
    }
}
