package com.example.presentation.subscriptions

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.Hospital
import com.example.models.HospitalSubscription
import com.example.models.SubscriptionStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.utils.DateTimeUtils
import com.example.utils.HospitalIdGenerator

@Composable
fun SubscriptionDetailScreen(
    hospital: Hospital,
    subscription: HospitalSubscription?,
    isBusy: Boolean,
    onAssignNewClicked: () -> Unit,
    onOpenHistoryClicked: () -> Unit,
    onChangeStatus: (SubscriptionStatus, String?, String?) -> Unit,
    onRenewOrExtend: (String, Boolean, String?) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    var showRenewDialog by remember { mutableStateOf<Boolean?>(null) } // true=renew, false=extend
    var showCancelDialog by remember { mutableStateOf(false) }
    var pendingStatusConfirm by remember { mutableStateOf<SubscriptionStatus?>(null) }

    if (subscription != null && showRenewDialog != null) {
        val isRenewal = showRenewDialog == true
        var expiryIso by remember {
            mutableStateOf(
                SubscriptionAccessPolicy.formatTimestampToIsoUtc(subscription.expiryAt)
                    .ifBlank { HospitalIdGenerator.todayIsoDate() },
            )
        }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRenewDialog = null },
            title = {
                Text(stringResource(if (isRenewal) R.string.sub_renew_button else R.string.sub_extend_button))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = expiryIso,
                        onValueChange = { expiryIso = it },
                        label = { Text(stringResource(R.string.sub_new_expiry_date_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("renew_expiry_input"),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.sub_internal_notes_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRenewDialog = null
                        onRenewOrExtend(expiryIso, isRenewal, note.ifBlank { null })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier.testTag("confirm_renew_extend_button"),
                ) {
                    Text(stringResource(R.string.hosp_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenewDialog = null }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    if (subscription != null && showCancelDialog) {
        var cancelDateIso by remember { mutableStateOf(HospitalIdGenerator.todayIsoDate()) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text(stringResource(R.string.sub_cancel_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.sub_cancel_confirm_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = cancelDateIso,
                        onValueChange = { cancelDateIso = it },
                        label = { Text(stringResource(R.string.sub_cancel_effective_date_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("cancel_effective_date_input"),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.sub_internal_notes_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelDialog = false
                        onChangeStatus(SubscriptionStatus.CANCELLED, cancelDateIso, note.ifBlank { null })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusErrorFg),
                    modifier = Modifier.testTag("confirm_cancel_sub_button"),
                ) {
                    Text(stringResource(R.string.sub_cancel_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    pendingStatusConfirm?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingStatusConfirm = null },
            title = { Text(stringResource(R.string.sub_status_confirm_title, target.label)) },
            text = { Text(stringResource(R.string.sub_status_confirm_desc, hospital.name, target.label)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingStatusConfirm = null
                        onChangeStatus(target, null, null)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier.testTag("confirm_sub_status_button"),
                ) {
                    Text(stringResource(R.string.hosp_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStatusConfirm = null }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("subscription_detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("sub_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hosp_back_cd))
                    }
                    Text(
                        text = stringResource(R.string.sub_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onOpenHistoryClicked, modifier = Modifier.testTag("sub_open_history_button")) {
                        Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.sub_history_title), tint = NavyPrimary)
                    }
                }
            }

            if (subscription == null) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(36.dp))
                            Text(stringResource(R.string.sub_none_assigned_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.sub_none_assigned_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(
                                onClick = onAssignNewClicked,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text(stringResource(R.string.sub_assign_button))
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            val eff = SubscriptionAccessPolicy.resolveEffectiveStatus(
                rawStatus = subscription.parsedStatus(),
                expiryAt = subscription.expiryAt,
                cancellationEffectiveAt = subscription.cancellationEffectiveAt,
                referenceTimeEpochMs = System.currentTimeMillis(),
            )
            val daysLeft = SubscriptionAccessPolicy.computeDaysRemaining(subscription.expiryAt, System.currentTimeMillis())
            val (bg, fg) = subscriptionStatusColors(eff)

            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = NavyPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(hospital.name, style = MaterialTheme.typography.titleLarge, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(subscription.planNameSnapshot, style = MaterialTheme.typography.bodyMedium, color = PureWhite.copy(alpha = 0.85f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusPillCustom(label = eff.label.uppercase(), containerColor = bg, contentColor = fg)
                            Text(
                                text = stringResource(R.string.sub_days_remaining_format, daysLeft),
                                style = MaterialTheme.typography.labelMedium,
                                color = PureWhite,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_plan_snapshot_section)) }

            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SubKeyValueRow(
                            stringResource(R.string.sub_price_label),
                            SubscriptionAccessPolicy.formatPaiseAsCurrency(subscription.planPricePaiseSnapshot, subscription.planCurrencySnapshot),
                        )
                        SubKeyValueRow(
                            stringResource(R.string.sub_limits_label),
                            "${subscription.maxEmployeesSnapshot} emp • ${subscription.maxDepartmentsSnapshot} dept • ${subscription.maxHrUsersSnapshot} HR",
                        )
                        SubKeyValueRow(
                            stringResource(R.string.sub_start_date_label),
                            SubscriptionAccessPolicy.formatTimestampToIsoUtc(subscription.startAt).ifBlank { "—" },
                        )
                        SubKeyValueRow(
                            stringResource(R.string.sub_expiry_date_label),
                            SubscriptionAccessPolicy.formatTimestampToIsoUtc(subscription.expiryAt).ifBlank { "—" },
                        )
                        if (subscription.trialEnabled) {
                            SubKeyValueRow(
                                stringResource(R.string.sub_trial_end_date_label),
                                SubscriptionAccessPolicy.formatTimestampToIsoUtc(subscription.trialEndAt).ifBlank { "—" },
                            )
                        }
                        if (subscription.cancellationEffectiveAt != null) {
                            SubKeyValueRow(
                                stringResource(R.string.sub_cancel_effective_date_label),
                                SubscriptionAccessPolicy.formatTimestampToIsoUtc(subscription.cancellationEffectiveAt),
                            )
                        }
                        if (subscription.featuresSnapshot.isNotEmpty()) {
                            SubKeyValueRow(
                                stringResource(R.string.sub_features_label),
                                subscription.featuresSnapshot.joinToString(", "),
                            )
                        }
                        if (subscription.warningDays.isNotEmpty()) {
                            SubKeyValueRow(
                                stringResource(R.string.sub_warnings_label),
                                subscription.warningDays.joinToString(", ") { "${it}d" },
                            )
                        }
                        if (!subscription.internalNotes.isNullOrBlank()) {
                            SubKeyValueRow(stringResource(R.string.sub_internal_notes_label), subscription.internalNotes)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        SubKeyValueRow(stringResource(R.string.hosp_last_updated_label), DateTimeUtils.formatTimestamp(subscription.updatedAt))
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_actions_section)) }

            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (eff != SubscriptionStatus.ACTIVE) {
                                Button(
                                    onClick = { pendingStatusConfirm = SubscriptionStatus.ACTIVE },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("sub_activate_button"),
                                ) {
                                    Text(stringResource(R.string.hosp_activate_button))
                                }
                            }
                            if (eff != SubscriptionStatus.SUSPENDED) {
                                OutlinedButton(
                                    onClick = { pendingStatusConfirm = SubscriptionStatus.SUSPENDED },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("sub_suspend_button"),
                                ) {
                                    Text(stringResource(R.string.hosp_suspend_button), color = StatusErrorFg)
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showRenewDialog = true },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("sub_renew_button"),
                            ) {
                                Text(stringResource(R.string.sub_renew_button))
                            }
                            OutlinedButton(
                                onClick = { showRenewDialog = false },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("sub_extend_button"),
                            ) {
                                Text(stringResource(R.string.sub_extend_button))
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (eff != SubscriptionStatus.CANCELLED) {
                                OutlinedButton(
                                    onClick = { showCancelDialog = true },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("sub_cancel_button"),
                                ) {
                                    Text(stringResource(R.string.sub_cancel_button), color = StatusErrorFg)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenHistoryClicked,
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.sub_history_button))
                            }
                        }
                        Button(
                            onClick = onAssignNewClicked,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sub_assign_another_button"),
                        ) {
                            Text(stringResource(R.string.sub_assign_button))
                        }
                    }
                }
            }
        }
    }
}
