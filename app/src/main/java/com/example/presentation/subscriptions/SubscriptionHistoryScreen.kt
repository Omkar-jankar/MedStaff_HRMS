package com.example.presentation.subscriptions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.HospitalSubscription
import com.example.models.SubscriptionHistoryEntry
import com.example.models.SubscriptionStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.StatusErrorFg
import com.example.utils.DateTimeUtils

@Composable
fun SubscriptionHistoryScreen(
    hospitalName: String,
    subscriptionsState: UiState<List<HospitalSubscription>>,
    historyState: UiState<List<SubscriptionHistoryEntry>>,
    onSubscriptionClicked: (String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("subscription_history_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("sub_history_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hosp_back_cd))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sub_history_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = hospitalName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_assigned_records_section)) }

            when (subscriptionsState) {
                is UiState.Loading -> item {
                    FoundationCard {
                        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.hosp_loading))
                        }
                    }
                }
                is UiState.Error -> item {
                    FoundationCard {
                        Text(subscriptionsState.message, color = StatusErrorFg, modifier = Modifier.padding(16.dp))
                    }
                }
                is UiState.Success -> {
                    if (subscriptionsState.data.isEmpty()) {
                        item {
                            FoundationCard {
                                Text(
                                    stringResource(R.string.sub_history_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        items(subscriptionsState.data, key = { it.id }) { sub ->
                            val st = sub.parsedStatus()
                            val (bg, fg) = subscriptionStatusColors(st)
                            FoundationCard(modifier = Modifier.clickable { onSubscriptionClicked(sub.id) }) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(sub.planNameSnapshot, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        StatusPillCustom(label = st.label.uppercase(), containerColor = bg, contentColor = fg)
                                    }
                                    Text(
                                        text = "${SubscriptionAccessPolicy.formatPaiseAsCurrency(sub.planPricePaiseSnapshot, sub.planCurrencySnapshot)} • ${SubscriptionAccessPolicy.formatTimestampToIsoUtc(sub.startAt)} → ${SubscriptionAccessPolicy.formatTimestampToIsoUtc(sub.expiryAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_immutable_timeline_section)) }

            item {
                when (historyState) {
                    is UiState.Loading -> FoundationCard {
                        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.hosp_loading))
                        }
                    }
                    is UiState.Error -> FoundationCard {
                        Text(historyState.message, color = StatusErrorFg, modifier = Modifier.padding(16.dp))
                    }
                    is UiState.Success -> {
                        if (historyState.data.isEmpty()) {
                            FoundationCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        stringResource(R.string.sub_timeline_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            FoundationCard {
                                Column {
                                    historyState.data.forEachIndexed { idx, entry ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                        val (bg, fg) = subscriptionStatusColors(SubscriptionStatus.fromRaw(entry.newStatus))
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(entry.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                                StatusPillCustom(label = entry.newStatus, containerColor = bg, contentColor = fg)
                                            }
                                            if (!entry.previousStatus.isNullOrBlank()) {
                                                Text(
                                                    text = "${entry.previousStatus} → ${entry.newStatus}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            if (!entry.note.isNullOrBlank()) {
                                                Text(entry.note, style = MaterialTheme.typography.bodySmall)
                                            }
                                            Text(
                                                text = "${entry.actorIdentifierMasked} • ${DateTimeUtils.formatTimestamp(entry.createdAt)}",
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
            }
        }
    }
}
