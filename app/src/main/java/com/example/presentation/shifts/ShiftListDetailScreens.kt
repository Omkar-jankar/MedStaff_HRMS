package com.example.presentation.shifts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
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
import com.example.domain.usecase.ShiftPolicy
import com.example.models.Department
import com.example.models.ShiftDashboardStats
import com.example.models.ShiftDefinition
import com.example.models.ShiftFilter
import com.example.models.ShiftHistoryEntry
import com.example.models.ShiftStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgDetailRow
import com.example.presentation.org.OrgEmptyCard
import com.example.presentation.org.OrgErrorCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import com.example.utils.DateTimeUtils

@Composable
internal fun ShiftTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    action: @Composable (() -> Unit)? = null,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("shift_back_button")) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.shift_back),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            action?.invoke()
        }
    }
}

@Composable
fun ShiftDashboardScreen(
    stats: ShiftDashboardStats,
    filteredShifts: List<ShiftDefinition>,
    departments: List<Department>,
    filter: ShiftFilter,
    canManage: Boolean,
    errorMessage: String?,
    onSearchChanged: (String) -> Unit,
    onDepartmentFilterSelected: (String?, Boolean) -> Unit,
    onStatusFilterSelected: (ShiftStatus?) -> Unit,
    onCreateClicked: () -> Unit,
    onShiftClicked: (ShiftDefinition) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    Column(modifier = modifier.fillMaxSize()) {
        ShiftTopBar(
            title = stringResource(R.string.shift_dashboard_title),
            subtitle = stringResource(R.string.shift_dashboard_subtitle),
            onBack = onBackClicked,
            action = if (canManage) {
                {
                    IconButton(
                        onClick = onCreateClicked,
                        modifier = Modifier.testTag("shift_create_top_button"),
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = stringResource(R.string.shift_create_action),
                            tint = NavyPrimary,
                        )
                    }
                }
            } else null,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("shift_dashboard_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                item { OrgErrorCard(message = errorMessage, onRetryClicked = {}) }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ShiftStatCard(
                        label = stringResource(R.string.shift_stat_total),
                        value = stats.totalShifts.toString(),
                        bg = StatusReadyBg,
                        fg = StatusReadyFg,
                        modifier = Modifier.weight(1f),
                    )
                    ShiftStatCard(
                        label = stringResource(R.string.shift_stat_active),
                        value = stats.activeShifts.toString(),
                        bg = StatusVerifiedBg,
                        fg = StatusVerifiedFg,
                        modifier = Modifier.weight(1f),
                    )
                    ShiftStatCard(
                        label = stringResource(R.string.shift_stat_inactive),
                        value = stats.inactiveShifts.toString(),
                        bg = StatusWarningBg,
                        fg = StatusWarningFg,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (canManage) {
                item {
                    Button(
                        onClick = onCreateClicked,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("shift_create_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.shift_create_action))
                    }
                }
            }

            if (stats.departmentCounts.isNotEmpty()) {
                item { SectionHeader(title = stringResource(R.string.shift_department_counts_title)) }
                item {
                    FoundationCard {
                        Column {
                            stats.departmentCounts.forEachIndexed { idx, item ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item.departmentName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusPillCustom(
                                        label = item.shiftCount.toString(),
                                        containerColor = StatusReadyBg,
                                        contentColor = StatusReadyFg,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (stats.recentlyUpdated.isNotEmpty()) {
                item { SectionHeader(title = stringResource(R.string.shift_recently_updated_title)) }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        stats.recentlyUpdated.forEach { s ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier
                                    .clickable { onShiftClicked(s) }
                                    .padding(vertical = 2.dp),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(s.shiftCode, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    Text(s.name, style = MaterialTheme.typography.bodySmall)
                                    Text("${s.startTimeLocal}–${s.endTimeLocal}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.shift_list_title)) }

            item {
                OutlinedTextField(
                    value = filter.searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.shift_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shift_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filter.status == null,
                        onClick = { onStatusFilterSelected(null) },
                        label = { Text(stringResource(R.string.shift_filter_all)) },
                        modifier = Modifier.testTag("shift_filter_status_all"),
                    )
                    FilterChip(
                        selected = filter.status == ShiftStatus.ACTIVE,
                        onClick = { onStatusFilterSelected(ShiftStatus.ACTIVE) },
                        label = { Text(stringResource(R.string.shift_status_active)) },
                        modifier = Modifier.testTag("shift_filter_status_active"),
                    )
                    FilterChip(
                        selected = filter.status == ShiftStatus.INACTIVE,
                        onClick = { onStatusFilterSelected(ShiftStatus.INACTIVE) },
                        label = { Text(stringResource(R.string.shift_status_inactive)) },
                        modifier = Modifier.testTag("shift_filter_status_inactive"),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !filter.generalOnly && filter.departmentId == null,
                        onClick = { onDepartmentFilterSelected(null, false) },
                        label = { Text(stringResource(R.string.emp_all_departments)) },
                    )
                    FilterChip(
                        selected = filter.generalOnly,
                        onClick = { onDepartmentFilterSelected(null, true) },
                        label = { Text(stringResource(R.string.shift_general_label)) },
                    )
                    departments.forEach { d ->
                        FilterChip(
                            selected = filter.departmentId == d.id,
                            onClick = { onDepartmentFilterSelected(d.id, false) },
                            label = { Text(d.name) },
                        )
                    }
                }
            }

            if (filteredShifts.isEmpty()) {
                item {
                    OrgEmptyCard(
                        icon = Icons.Outlined.Schedule,
                        title = stringResource(R.string.shift_list_title),
                        desc = stringResource(R.string.shift_empty_list),
                    )
                }
            } else {
                items(filteredShifts, key = { it.id }) { shift ->
                    ShiftListItemCard(
                        shift = shift,
                        onClick = { onShiftClicked(shift) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftStatCard(
    label: String,
    value: String,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = fg)
            Text(label, style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}

@Composable
private fun ShiftListItemCard(
    shift: ShiftDefinition,
    onClick: () -> Unit,
) {
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("shift_item_${shift.shiftCode}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(shift.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${shift.shiftCode} · ${shift.parsedType().label}",
                        fontFamily = JetBrainsMono,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPillCustom(
                    label = if (shift.active) stringResource(R.string.shift_status_active) else stringResource(R.string.shift_status_inactive),
                    containerColor = if (shift.active) StatusVerifiedBg else StatusErrorBg,
                    contentColor = if (shift.active) StatusVerifiedFg else StatusErrorFg,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${shift.startTimeLocal} – ${shift.endTimeLocal}",
                    fontFamily = JetBrainsMono,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = NavyPrimary,
                )
                if (shift.overnight) {
                    StatusPillCustom(
                        label = stringResource(R.string.shift_overnight_badge),
                        containerColor = MedicalTealContainer,
                        contentColor = OnMedicalTealContainer,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = shift.departmentName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.shift_general_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.shift_net_hours_short,
                        ShiftPolicy.formatMinutesAsHours(shift.netWorkingMinutes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MedicalTeal,
                )
            }
        }
    }
}

@Composable
fun ShiftDetailScreen(
    shift: ShiftDefinition,
    canManage: Boolean,
    saving: Boolean,
    onEditClicked: () -> Unit,
    onHistoryClicked: () -> Unit,
    onSetActiveConfirmed: (Boolean, String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showStatusDialog by remember { mutableStateOf(false) }
    var statusReason by remember { mutableStateOf("") }
    val targetActive = !shift.active

    if (showStatusDialog) {
        AlertDialog(
            onDismissRequest = { showStatusDialog = false },
            title = {
                Text(
                    if (targetActive) stringResource(R.string.shift_confirm_activate_title)
                    else stringResource(R.string.shift_confirm_deactivate_title),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (targetActive) stringResource(R.string.shift_confirm_activate_body, shift.name)
                        else stringResource(R.string.shift_confirm_deactivate_body, shift.name),
                    )
                    OutlinedTextField(
                        value = statusReason,
                        onValueChange = { statusReason = it },
                        label = { Text(stringResource(R.string.shift_reason_optional)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("shift_status_reason_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStatusDialog = false
                        onSetActiveConfirmed(targetActive, statusReason)
                        statusReason = ""
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (targetActive) StatusVerifiedFg else StatusErrorFg,
                        contentColor = PureWhite,
                    ),
                    modifier = Modifier.testTag("shift_status_confirm_button"),
                ) {
                    Text(
                        if (targetActive) stringResource(R.string.shift_activate_action)
                        else stringResource(R.string.shift_deactivate_action),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showStatusDialog = false }) {
                    Text(stringResource(R.string.shift_cancel))
                }
            },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        ShiftTopBar(
            title = shift.name,
            subtitle = "${shift.shiftCode} · ${shift.parsedType().label}",
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("shift_detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                FoundationCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (shift.overnight) {
                                    Icon(Icons.Outlined.NightsStay, contentDescription = stringResource(R.string.shift_overnight_badge), tint = MedicalTeal)
                                } else {
                                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = NavyPrimary)
                                }
                                Text(
                                    text = "${shift.startTimeLocal} – ${shift.endTimeLocal}",
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            StatusPillCustom(
                                label = if (shift.active) stringResource(R.string.shift_status_active) else stringResource(R.string.shift_status_inactive),
                                containerColor = if (shift.active) StatusVerifiedBg else StatusErrorBg,
                                contentColor = if (shift.active) StatusVerifiedFg else StatusErrorFg,
                            )
                        }
                        if (shift.description.isNotBlank()) {
                            Text(shift.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OrgDetailRow(stringResource(R.string.shift_code_label), shift.shiftCode)
                        OrgDetailRow(stringResource(R.string.shift_department_label), shift.departmentName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.shift_general_label))
                        OrgDetailRow(stringResource(R.string.shift_timezone_label), shift.hospitalTimezone)
                        OrgDetailRow(stringResource(R.string.shift_gross_duration_label), ShiftPolicy.formatMinutesAsHours(shift.grossDurationMinutes))
                        OrgDetailRow(stringResource(R.string.shift_paid_breaks_label), ShiftPolicy.formatMinutesAsHours(shift.paidBreakMinutes))
                        OrgDetailRow(stringResource(R.string.shift_unpaid_breaks_label), ShiftPolicy.formatMinutesAsHours(shift.unpaidBreakMinutes))
                        OrgDetailRow(stringResource(R.string.shift_net_working_label), ShiftPolicy.formatMinutesAsHours(shift.netWorkingMinutes))
                        OrgDetailRow(stringResource(R.string.shift_working_days_label), ShiftPolicy.formatDays(shift.weeklyWorkingDays))
                        OrgDetailRow(stringResource(R.string.shift_min_max_hours_label), "${ShiftPolicy.formatMinutesAsHours(shift.minWorkingHoursMinutes)} / ${ShiftPolicy.formatMinutesAsHours(shift.maxWorkingHoursMinutes)}")
                        OrgDetailRow(stringResource(R.string.shift_assigned_employees_label), shift.assignedEmployeeCount.toString())
                    }
                }
            }

            if (shift.breaks.isNotEmpty()) {
                item { SectionHeader(title = stringResource(R.string.shift_breaks_section)) }
                item {
                    FoundationCard {
                        Column {
                            shift.breaks.forEachIndexed { idx, b ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(b.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        val window = if (b.startTimeLocal.isNotBlank() && b.endTimeLocal.isNotBlank()) {
                                            "${b.startTimeLocal} – ${b.endTimeLocal} · "
                                        } else ""
                                        Text(
                                            text = "$window${b.durationMinutes} min",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    StatusPillCustom(
                                        label = b.parsedBreakType().label,
                                        containerColor = StatusReadyBg,
                                        contentColor = StatusReadyFg,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.shift_attendance_rules_section)) }
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrgDetailRow(stringResource(R.string.shift_grace_period_label), "${shift.gracePeriodMinutes} min")
                        OrgDetailRow(stringResource(R.string.shift_late_after_grace_label), if (shift.lateMarkAfterGrace) stringResource(R.string.shift_yes) else stringResource(R.string.shift_no))
                        OrgDetailRow(stringResource(R.string.shift_late_threshold_label), "${shift.lateMarkThresholdMinutes} min")
                        OrgDetailRow(stringResource(R.string.shift_max_late_marks_label), "${shift.maxLateMarksPerPeriod} / ${shift.lateMarkPeriodDays} days")
                        OrgDetailRow(stringResource(R.string.shift_late_action_label), shift.parsedLateMarkAction().label)
                        OrgDetailRow(stringResource(R.string.shift_half_day_hours_label), ShiftPolicy.formatMinutesAsHours(shift.halfDayWorkingHoursMinutes))
                        OrgDetailRow(stringResource(R.string.shift_half_day_threshold_label), "${shift.halfDayThresholdMinutes} min")
                        OrgDetailRow(stringResource(R.string.shift_min_presence_label), ShiftPolicy.formatMinutesAsHours(shift.minimumPresenceMinutes))
                        OrgDetailRow(stringResource(R.string.shift_half_day_policy_label), shift.parsedHalfDayPolicy().label)
                        Text(
                            text = stringResource(R.string.shift_no_salary_deduction_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canManage) {
                        Button(
                            onClick = onEditClicked,
                            enabled = !saving,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("shift_edit_button"),
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.shift_edit_action))
                        }
                        OutlinedButton(
                            onClick = { showStatusDialog = true },
                            enabled = !saving,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("shift_toggle_active_button"),
                        ) {
                            Icon(
                                if (shift.active) Icons.Outlined.Block else Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = if (shift.active) StatusErrorFg else StatusVerifiedFg,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (shift.active) stringResource(R.string.shift_deactivate_action)
                                else stringResource(R.string.shift_activate_action),
                                color = if (shift.active) StatusErrorFg else StatusVerifiedFg,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onHistoryClicked,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("shift_view_history_button"),
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.shift_history_action))
                    }
                    Text(
                        text = stringResource(R.string.shift_no_delete_policy_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun ShiftHistoryScreen(
    shift: ShiftDefinition?,
    entries: List<ShiftHistoryEntry>,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    Column(modifier = modifier.fillMaxSize()) {
        ShiftTopBar(
            title = stringResource(R.string.shift_history_title),
            subtitle = shift?.let { "${it.name} (${it.shiftCode})" },
            onBack = onBackClicked,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("shift_history_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (entries.isEmpty()) {
                item {
                    OrgEmptyCard(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.shift_history_title),
                        desc = stringResource(R.string.shift_history_empty),
                    )
                }
            } else {
                items(entries, key = { it.id }) { entry ->
                    FoundationCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(entry.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = NavyPrimary)
                                Text(DateTimeUtils.formatTimestamp(entry.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "${entry.actorLabel} (${entry.actorRole})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (entry.previousValues.isNotBlank()) {
                                Text("Before: ${entry.previousValues}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (entry.newValues.isNotBlank()) {
                                Text("After: ${entry.newValues}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                            if (!entry.reason.isNullOrBlank()) {
                                Text("Reason: ${entry.reason}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                            }
                        }
                    }
                }
            }
        }
    }
}
