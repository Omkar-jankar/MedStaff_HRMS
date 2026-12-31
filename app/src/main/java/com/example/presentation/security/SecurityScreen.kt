package com.example.presentation.security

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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SyncLock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg

@Composable
fun SecurityScreen(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionHeader(title = stringResource(R.string.section_security_controls))
            }

            item {
                FoundationCard {
                    Column {
                        SecurityRuleRow(
                            icon = Icons.Outlined.Block,
                            title = stringResource(R.string.sec_default_deny_title),
                            description = stringResource(R.string.sec_default_deny_desc),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        SecurityRuleRow(
                            icon = Icons.Outlined.VerifiedUser,
                            title = stringResource(R.string.sec_zero_client_trust_title),
                            description = stringResource(R.string.sec_zero_client_trust_desc),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        SecurityRuleRow(
                            icon = Icons.Outlined.Lock,
                            title = stringResource(R.string.sec_immutable_rbac_title),
                            description = stringResource(R.string.sec_immutable_rbac_desc),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        SecurityRuleRow(
                            icon = Icons.Outlined.Shield,
                            title = stringResource(R.string.sec_cross_hospital_title),
                            description = stringResource(R.string.sec_cross_hospital_desc),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        SecurityRuleRow(
                            icon = Icons.Outlined.Policy,
                            title = stringResource(R.string.sec_pii_payroll_title),
                            description = stringResource(R.string.sec_pii_payroll_desc),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        SecurityRuleRow(
                            icon = Icons.Outlined.Lock,
                            title = stringResource(R.string.sec_audit_immutable_title),
                            description = stringResource(R.string.sec_audit_immutable_desc),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        SecurityRuleRow(
                            icon = Icons.Outlined.SyncLock,
                            title = stringResource(R.string.sec_idempotency_title),
                            description = stringResource(R.string.sec_idempotency_desc),
                        )
                    }
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.section_phase_guardrails))
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GuardrailLine(stringResource(R.string.guardrail_no_login))
                        GuardrailLine(stringResource(R.string.guardrail_no_dummy))
                        GuardrailLine(stringResource(R.string.guardrail_no_paid))
                        GuardrailLine(stringResource(R.string.guardrail_no_branches))
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SecurityRuleRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusPillCustom(
                    label = stringResource(R.string.status_enforced),
                    containerColor = StatusVerifiedBg,
                    contentColor = StatusVerifiedFg,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GuardrailLine(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = StatusVerifiedFg,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
