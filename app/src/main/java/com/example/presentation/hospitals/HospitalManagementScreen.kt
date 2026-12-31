package com.example.presentation.hospitals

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.models.Hospital
import com.example.models.HospitalFilter
import com.example.models.HospitalStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun HospitalManagementScreen(
    hospitalsState: UiState<List<Hospital>>,
    filteredHospitals: List<Hospital>,
    searchQuery: String,
    selectedFilter: HospitalFilter,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (HospitalFilter) -> Unit,
    onRegisterClicked: () -> Unit,
    onHospitalClicked: (Hospital) -> Unit,
    onEditClicked: (Hospital) -> Unit,
    onStatusChangeRequested: (String, HospitalStatus) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    var pendingStatusAction by remember { mutableStateOf<Pair<Hospital, HospitalStatus>?>(null) }

    pendingStatusAction?.let { (hospital, targetStatus) ->
        AlertDialog(
            onDismissRequest = { pendingStatusAction = null },
            title = { Text(stringResource(R.string.hosp_status_confirm_title, targetStatus.label)) },
            text = { Text(stringResource(R.string.hosp_status_confirm_desc, hospital.name, targetStatus.label)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingStatusAction = null
                        onStatusChangeRequested(hospital.id, targetStatus)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier.testTag("confirm_hospital_status_button"),
                ) {
                    Text(stringResource(R.string.hosp_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStatusAction = null }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .testTag("hospital_list_lazy_column"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = onBackClicked,
                        modifier = Modifier.testTag("hospital_list_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.hosp_back_cd),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.hosp_mgmt_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.hosp_mgmt_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.hosp_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChanged("") }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.hosp_clear_search_cd),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hospital_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterOptionChip(
                        label = stringResource(R.string.hosp_filter_all),
                        selected = selectedFilter == HospitalFilter.ALL,
                        testTag = "filter_all",
                        onClick = { onFilterSelected(HospitalFilter.ALL) },
                    )
                    FilterOptionChip(
                        label = stringResource(R.string.hosp_filter_active),
                        selected = selectedFilter == HospitalFilter.ACTIVE,
                        testTag = "filter_active",
                        onClick = { onFilterSelected(HospitalFilter.ACTIVE) },
                    )
                    FilterOptionChip(
                        label = stringResource(R.string.hosp_filter_inactive),
                        selected = selectedFilter == HospitalFilter.INACTIVE,
                        testTag = "filter_inactive",
                        onClick = { onFilterSelected(HospitalFilter.INACTIVE) },
                    )
                    FilterOptionChip(
                        label = stringResource(R.string.hosp_filter_suspended),
                        selected = selectedFilter == HospitalFilter.SUSPENDED,
                        testTag = "filter_suspended",
                        onClick = { onFilterSelected(HospitalFilter.SUSPENDED) },
                    )
                    FilterOptionChip(
                        label = stringResource(R.string.hosp_filter_with_admin),
                        selected = selectedFilter == HospitalFilter.WITH_ADMIN,
                        testTag = "filter_with_admin",
                        onClick = { onFilterSelected(HospitalFilter.WITH_ADMIN) },
                    )
                }
            }

            when (hospitalsState) {
                is UiState.Loading -> {
                    item {
                        FoundationCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.hosp_loading))
                            }
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        FoundationCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = hospitalsState.message,
                                    color = StatusErrorFg,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
                is UiState.Success -> {
                    if (filteredHospitals.isEmpty()) {
                        item {
                            FoundationCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LocalHospital,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.hosp_empty_title),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = stringResource(R.string.hosp_empty_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredHospitals, key = { it.id.ifBlank { it.hospitalCode } }) { hospital ->
                            HospitalListCard(
                                hospital = hospital,
                                onViewDetails = { onHospitalClicked(hospital) },
                                onEdit = { onEditClicked(hospital) },
                                onRequestStatus = { status -> pendingStatusAction = hospital to status },
                            )
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onRegisterClicked,
            containerColor = NavyPrimary,
            contentColor = PureWhite,
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.hosp_register_fab)) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("register_hospital_fab"),
        )
    }
}

@Composable
private fun FilterOptionChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        modifier = Modifier.testTag(testTag),
    )
}

@Composable
private fun HospitalListCard(
    hospital: Hospital,
    onViewDetails: () -> Unit,
    onEdit: () -> Unit,
    onRequestStatus: (HospitalStatus) -> Unit,
) {
    val status = hospital.parsedStatus()
    val (pillBg, pillFg) = hospitalStatusColors(status)

    FoundationCard(modifier = Modifier.testTag("hospital_card_${hospital.id}")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StatusReadyBg,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.LocalHospital,
                                contentDescription = null,
                                tint = NavyPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = hospital.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = hospital.id.ifBlank { hospital.hospitalCode },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                StatusPillCustom(
                    label = status.label.uppercase(),
                    containerColor = pillBg,
                    contentColor = pillFg,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(hospital.city, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!hospital.registrationDateIso.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(hospital.registrationDateIso, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = if (hospital.hasInitialAdmin()) {
                        "${hospital.primaryAdminName.orEmpty().ifBlank { hospital.primaryAdminUserId.orEmpty() }} (${hospital.primaryAdminUserId.orEmpty()})"
                    } else {
                        stringResource(R.string.hosp_admin_not_assigned)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hospital.hasInitialAdmin()) MaterialTheme.colorScheme.onSurface else StatusWarningFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onViewDetails,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(stringResource(R.string.hosp_view_details))
                }
                TextButton(onClick = onEdit, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.hosp_edit_button))
                }
                if (status != HospitalStatus.ACTIVE) {
                    TextButton(
                        onClick = { onRequestStatus(HospitalStatus.ACTIVE) },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(stringResource(R.string.hosp_activate_button))
                    }
                }
                if (status != HospitalStatus.INACTIVE) {
                    TextButton(
                        onClick = { onRequestStatus(HospitalStatus.INACTIVE) },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(stringResource(R.string.hosp_deactivate_button))
                    }
                }
                if (status != HospitalStatus.SUSPENDED) {
                    TextButton(
                        onClick = { onRequestStatus(HospitalStatus.SUSPENDED) },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(stringResource(R.string.hosp_suspend_button), color = StatusErrorFg)
                    }
                }
            }
        }
    }
}

fun hospitalStatusColors(status: HospitalStatus) = when (status) {
    HospitalStatus.ACTIVE -> StatusVerifiedBg to StatusVerifiedFg
    HospitalStatus.INACTIVE -> StatusWarningBg to StatusWarningFg
    HospitalStatus.SUSPENDED -> StatusErrorBg to StatusErrorFg
}

@Composable
internal fun HospitalSpacerSmall() = Spacer(modifier = Modifier.width(6.dp))
