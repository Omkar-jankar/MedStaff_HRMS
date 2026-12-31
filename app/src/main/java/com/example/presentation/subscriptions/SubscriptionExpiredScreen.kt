package com.example.presentation.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.SubscriptionAccessDecision
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.utils.DateTimeUtils

@Composable
fun SubscriptionExpiredScreen(
    blocked: SubscriptionAccessDecision.Blocked,
    onRetryCheck: () -> Unit,
    onSignOutClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = subscriptionStatusColors(blocked.effectiveStatus)
    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("subscription_expired_screen"),
        contentAlignment = Alignment.Center,
    ) {
        FoundationCard(modifier = Modifier.widthIn(max = 460.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LockClock,
                    contentDescription = null,
                    tint = StatusErrorFg,
                    modifier = Modifier.size(48.dp),
                )
                StatusPillCustom(
                    label = blocked.effectiveStatus.label.uppercase(),
                    containerColor = bg,
                    contentColor = fg,
                )
                Text(
                    text = stringResource(R.string.sub_blocked_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = blocked.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (blocked.hospitalName.isNotBlank()) {
                    SubKeyValueRow(stringResource(R.string.hosp_name_label), blocked.hospitalName)
                }
                if (blocked.planName.isNotBlank()) {
                    SubKeyValueRow(stringResource(R.string.sub_plan_name_label), blocked.planName)
                }
                blocked.expiryAtEpochMs?.let { ms ->
                    SubKeyValueRow(stringResource(R.string.sub_expiry_date_label), DateTimeUtils.formatEpochMillis(ms))
                }
                blocked.cancellationEffectiveAtEpochMs?.let { ms ->
                    SubKeyValueRow(stringResource(R.string.sub_cancel_effective_date_label), DateTimeUtils.formatEpochMillis(ms))
                }
                Text(
                    text = stringResource(R.string.sub_data_preserved_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onRetryCheck,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sub_blocked_retry_button"),
                ) {
                    Text(stringResource(R.string.sub_recheck_access_button))
                }
                OutlinedButton(
                    onClick = onSignOutClicked,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sub_blocked_logout_button"),
                ) {
                    Text(stringResource(R.string.sa_logout_button))
                }
            }
        }
    }
}
