package com.example.presentation.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.UiState
import com.example.models.CheckState
import com.example.models.FoundationSnapshot
import com.example.presentation.components.DiagnosticRow
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.services.SyncReadinessState
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.utils.DateTimeUtils

@Composable
fun OverviewScreen(
    foundationState: UiState<FoundationSnapshot>,
    syncReadiness: SyncReadinessState,
    isRefreshing: Boolean,
    onVerifyClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                HeroFoundationBanner(
                    isRefreshing = isRefreshing,
                    onVerifyClicked = onVerifyClicked,
                )
            }

            item {
                SectionHeader(title = stringResource(R.string.section_firebase_status))
            }

            item {
                when (foundationState) {
                    is UiState.Loading -> LoadingDiagnosticsCard()
                    is UiState.Error -> ErrorDiagnosticsCard(
                        message = foundationState.message,
                        onRetry = onVerifyClicked,
                    )
                    is UiState.Success -> FirebaseStatusCard(snapshot = foundationState.data)
                }
            }

            item {
                SectionHeader(title = stringResource(R.string.section_offline_sync))
            }

            item {
                OfflineSyncCard(
                    foundationState = foundationState,
                    syncReadiness = syncReadiness,
                )
            }

            item {
                SectionHeader(title = stringResource(R.string.section_tenant_roles))
            }

            item {
                MultiHospitalRolesCard()
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun HeroFoundationBanner(
    isRefreshing: Boolean,
    onVerifyClicked: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_architecture_hero_1798116227413)
    } else {
        null
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        color = NavyPrimary,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_architecture_hero_1798116227413,
                contentDescription = null,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                NavyPrimary.copy(alpha = 0.72f),
                                NavyPrimary.copy(alpha = 0.90f),
                            ),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PureWhite.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = stringResource(R.string.phase_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.hero_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = PureWhite,
                )
                Text(
                    text = stringResource(R.string.hero_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PureWhite.copy(alpha = 0.86f),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onVerifyClicked,
                    enabled = !isRefreshing,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PureWhite,
                        contentColor = NavyPrimary,
                    ),
                    modifier = Modifier.testTag("verify_connection_button"),
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = NavyPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_verifying))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_verify_now))
                    }
                }
            }
        }
    }
}

@Composable
private fun FirebaseStatusCard(snapshot: FoundationSnapshot) {
    FoundationCard {
        Column {
            DiagnosticRow(
                icon = Icons.Outlined.VerifiedUser,
                label = stringResource(R.string.label_firebase_app),
                detail = "${stringResource(R.string.label_project_id)}: ${snapshot.firebaseProjectId}",
                state = if (snapshot.firebaseInitialized) CheckState.VERIFIED else CheckState.ERROR,
                monoDetail = true,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            DiagnosticRow(
                icon = Icons.Outlined.Storage,
                label = stringResource(R.string.label_firestore_db),
                detail = snapshot.firestoreStatusMessage,
                state = snapshot.firestoreConnectedState,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            DiagnosticRow(
                icon = Icons.Outlined.Key,
                label = stringResource(R.string.label_auth_sdk),
                detail = stringResource(R.string.settings_auth_detail),
                state = if (snapshot.authSdkPrepared) CheckState.READY else CheckState.ERROR,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            DiagnosticRow(
                icon = Icons.Outlined.NotificationsActive,
                label = stringResource(R.string.label_fcm_sdk),
                detail = stringResource(R.string.settings_fcm_detail),
                state = if (snapshot.fcmSdkPrepared) CheckState.READY else CheckState.PENDING_PHASE_2,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(R.string.label_last_checked)}: ${snapshot.lastCheckedLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = snapshot.firestoreDatabaseId.takeLast(12),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun OfflineSyncCard(
    foundationState: UiState<FoundationSnapshot>,
    syncReadiness: SyncReadinessState,
) {
    val snapshot = (foundationState as? UiState.Success)?.data
    val cacheMb = DateTimeUtils.formatBytesAsMb(snapshot?.offlineCacheSizeBytes ?: 104857600L)
    val networkState = if (syncReadiness.isOnline) CheckState.VERIFIED else CheckState.OFFLINE
    val networkText = if (syncReadiness.isOnline) {
        stringResource(R.string.label_online)
    } else {
        stringResource(R.string.label_offline)
    }

    FoundationCard {
        Column {
            DiagnosticRow(
                icon = if (syncReadiness.isOnline) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                label = stringResource(R.string.label_network_state),
                detail = networkText,
                state = networkState,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            DiagnosticRow(
                icon = Icons.Outlined.Storage,
                label = stringResource(R.string.label_offline_cache),
                detail = stringResource(R.string.label_cache_mb_format, cacheMb),
                state = if (snapshot?.offlinePersistenceEnabled == true) CheckState.VERIFIED else CheckState.READY,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            DiagnosticRow(
                icon = Icons.Outlined.Sync,
                label = stringResource(R.string.label_pending_queue),
                detail = stringResource(R.string.label_pending_ops_format, syncReadiness.pendingOperations),
                state = CheckState.READY,
            )
        }
    }
}

@Composable
private fun MultiHospitalRolesCard() {
    FoundationCard {
        Column {
            RoleRow(
                icon = Icons.Outlined.AdminPanelSettings,
                title = stringResource(R.string.role_super_admin),
                description = stringResource(R.string.role_super_admin_desc),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            RoleRow(
                icon = Icons.Outlined.LocalHospital,
                title = stringResource(R.string.role_hospital_admin),
                description = stringResource(R.string.role_hospital_admin_desc),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            RoleRow(
                icon = Icons.Outlined.Groups,
                title = stringResource(R.string.role_hr_manager),
                description = stringResource(R.string.role_hr_manager_desc),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            RoleRow(
                icon = Icons.Outlined.Badge,
                title = stringResource(R.string.role_employee),
                description = stringResource(R.string.role_employee_desc),
            )
        }
    }
}

@Composable
private fun RoleRow(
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LoadingDiagnosticsCard() {
    FoundationCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
            )
            Text(
                text = stringResource(R.string.action_verifying),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ErrorDiagnosticsCard(
    message: String,
    onRetry: () -> Unit,
) {
    FoundationCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Button(
                onClick = onRetry,
                modifier = Modifier.testTag("retry_verify_button"),
            ) {
                Text(stringResource(R.string.action_verify_now))
            }
        }
    }
}
