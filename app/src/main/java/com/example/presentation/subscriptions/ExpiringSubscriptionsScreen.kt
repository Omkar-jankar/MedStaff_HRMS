package com.example.presentation.subscriptions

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.models.SubscriptionFilter
import com.example.models.SubscriptionOverviewItem
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun ExpiringSubscriptionsScreen(
    overviewState: UiState<List<SubscriptionOverviewItem>>,
    filteredItems: List<SubscriptionOverviewItem>,
    selectedFilter: SubscriptionFilter,
    isBusy: Boolean,
    isSchedulerConfigured: Boolean,
    onFilterSelected: (SubscriptionFilter) -> Unit,
    onRefreshExpirySweep: () -> Unit,
    onOpenPlans: () -> Unit,
    onItemClicked: (SubscriptionOverviewItem) -> Unit,
    onSendNoticeClicked: (SubscriptionOverviewItem) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("expiring_subscriptions_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("expiring_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.hosp_back_cd))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sub_overview_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.sub_overview_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                FoundationCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.sub_scheduler_status_label),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            StatusPillCustom(
                                label = if (isSchedulerConfigured) "AUTO ACTIVE" else "PENDING_BACKEND",
                                containerColor = if (isSchedulerConfigured) StatusReadyBg else StatusWarningBg,
                                contentColor = if (isSchedulerConfigured) StatusReadyFg else StatusWarningFg,
                            )
                        }
                        Text(
                            text = stringResource(R.string.sub_scheduler_spark_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onRefreshExpirySweep,
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("refresh_expiry_sweep_button"),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.sub_refresh_expiry_button))
                            }
                            OutlinedButton(
                                onClick = onOpenPlans,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("open_plans_from_overview_button"),
                            ) {
                                Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.sub_plans_short))
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val filters = listOf(
                        SubscriptionFilter.ALL to R.string.hosp_filter_all,
                        SubscriptionFilter.ACTIVE to R.string.sub_filter_active,
                        SubscriptionFilter.TRIAL to R.string.sub_filter_trial,
                        SubscriptionFilter.EXPIRING_SOON to R.string.sub_filter_expiring,
                        SubscriptionFilter.EXPIRED to R.string.sub_filter_expired,
                        SubscriptionFilter.SUSPENDED to R.string.sub_filter_suspended,
                        SubscriptionFilter.CANCELLED to R.string.sub_filter_cancelled,
                        SubscriptionFilter.PENDING to R.string.sub_filter_pending,
                    )
                    filters.forEach { (filter, labelRes) ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { onFilterSelected(filter) },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.testTag("sub_filter_chip_${filter.name.lowercase()}"),
                        )
                    }
                }
            }

            when (overviewState) {
                is UiState.Loading -> item {
                    FoundationCard {
                        Row(modifier = Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.hosp_loading))
                        }
                    }
                }
                is UiState.Error -> item {
                    FoundationCard {
                        Text(overviewState.message, color = StatusErrorFg, modifier = Modifier.padding(16.dp))
                    }
                }
                is UiState.Success -> {
                    if (filteredItems.isEmpty()) {
                        item {
                            FoundationCard {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(32.dp))
                                    Text(stringResource(R.string.sub_overview_empty_title), fontWeight = FontWeight.SemiBold)
                                    Text(
                                        stringResource(R.string.sub_overview_empty_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredItems, key = { "${it.hospitalId}_${it.subscription.id}" }) { item ->
                            val (bg, fg) = subscriptionStatusColors(item.effectiveStatus)
                            FoundationCard(
                                modifier = Modifier
                                    .clickable { onItemClicked(item) }
                                    .testTag("sub_overview_card_${item.hospitalId}"),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.hospitalName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${item.hospitalCity} • ${item.subscription.planNameSnapshot}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        StatusPillCustom(
                                            label = item.effectiveStatus.label.uppercase(),
                                            containerColor = bg,
                                            contentColor = fg,
                                        )
                                    }
                                    SubKeyValueRow(
                                        stringResource(R.string.sub_expiry_date_label),
                                        "${SubscriptionAccessPolicy.formatTimestampToIsoUtc(item.subscription.expiryAt)} (${stringResource(R.string.sub_days_remaining_format, item.daysRemaining)})",
                                    )
                                    if (item.matchedWarningThresholdDays != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            StatusPillCustom(
                                                label = "≤ ${item.matchedWarningThresholdDays}D WARNING",
                                                containerColor = StatusWarningBg,
                                                contentColor = StatusWarningFg,
                                            )
                                            OutlinedButton(
                                                onClick = { onSendNoticeClicked(item) },
                                                enabled = !isBusy,
                                                modifier = Modifier.height(48.dp),
                                            ) {
                                                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(stringResource(R.string.sub_notify_button))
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
}
