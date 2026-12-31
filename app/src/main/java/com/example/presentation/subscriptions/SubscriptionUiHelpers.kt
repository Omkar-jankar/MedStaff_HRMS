package com.example.presentation.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.models.PlanStatus
import com.example.models.SubscriptionStatus
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

internal fun subscriptionStatusColors(status: SubscriptionStatus): Pair<Color, Color> = when (status) {
    SubscriptionStatus.ACTIVE -> StatusVerifiedBg to StatusVerifiedFg
    SubscriptionStatus.TRIAL -> StatusReadyBg to StatusReadyFg
    SubscriptionStatus.PENDING -> StatusWarningBg to StatusWarningFg
    SubscriptionStatus.EXPIRED, SubscriptionStatus.SUSPENDED, SubscriptionStatus.CANCELLED ->
        StatusErrorBg to StatusErrorFg
}

internal fun planStatusColors(status: PlanStatus): Pair<Color, Color> = when (status) {
    PlanStatus.ACTIVE -> StatusVerifiedBg to StatusVerifiedFg
    PlanStatus.INACTIVE -> StatusErrorBg to StatusErrorFg
}

@Composable
internal fun SubKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.55f),
        )
    }
}
