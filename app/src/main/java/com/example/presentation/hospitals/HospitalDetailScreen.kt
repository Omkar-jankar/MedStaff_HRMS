package com.example.presentation.hospitals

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.UiState
import com.example.models.AdminAccountStatus
import com.example.models.AuditLog
import com.example.models.Hospital
import com.example.models.HospitalStatus
import com.example.models.JoiningProbationDashboardStats
import com.example.models.CalendarAggregateStats
import com.example.models.ShiftAggregateStats
import com.example.models.ShiftAssignmentAggregateStats
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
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
import com.example.utils.DateTimeUtils

@Composable
fun HospitalDetailScreen(
    hospital: Hospital?,
    auditLogsState: UiState<List<AuditLog>>,
    isActionInProgress: Boolean,
    onEditClicked: (Hospital) -> Unit,
    onStatusChanged: (HospitalStatus) -> Unit,
    onCreateAdminClicked: () -> Unit,
    onToggleAdminActive: (Boolean) -> Unit,
    onResetAdminClicked: () -> Unit,
    onAssignSubscriptionClicked: () -> Unit = {},
    onViewSubscriptionClicked: () -> Unit = {},
    onViewSubscriptionHistoryClicked: () -> Unit = {},
    joiningProbationStats: JoiningProbationDashboardStats? = null,
    shiftAggregateStats: ShiftAggregateStats? = null,
    shiftAssignmentStats: ShiftAssignmentAggregateStats? = null,
    calendarStats: CalendarAggregateStats? = null,
    dutyRosterStats: com.example.models.DutyRosterAggregateStats? = null,
    staffingStats: com.example.models.StaffingAggregateStats? = null,
    attendanceStats: com.example.models.AttendanceAggregateStats? = null,
    attendanceCorrectionStats: com.example.models.AttendanceCorrectionAggregateStats? = null,
    leaveStats: com.example.models.LeaveAggregateStats? = null,
    overtimeStats: com.example.models.OvertimeAggregateStats? = null,
    outdoorDutyStats: com.example.models.OutdoorDutyAggregateStats? = null,
    payrollStats: com.example.models.PayrollAggregateStats? = null,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    var pendingHospitalStatus by remember { mutableStateOf<HospitalStatus?>(null) }

    if (hospital != null && pendingHospitalStatus != null) {
        val target = pendingHospitalStatus!!
        AlertDialog(
            onDismissRequest = { pendingHospitalStatus = null },
            title = { Text(stringResource(R.string.hosp_status_confirm_title, target.label)) },
            text = { Text(stringResource(R.string.hosp_status_confirm_desc, hospital.name, target.label)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingHospitalStatus = null
                        onStatusChanged(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                    modifier = Modifier.testTag("confirm_detail_status_button"),
                ) {
                    Text(stringResource(R.string.hosp_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingHospitalStatus = null }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (hospital == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Box
        }

        val status = hospital.parsedStatus()
        val (pillBg, pillFg) = hospitalStatusColors(status)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("hospital_detail_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("hospital_detail_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.hosp_back_cd),
                        )
                    }
                    Text(
                        text = stringResource(R.string.hosp_detail_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { onEditClicked(hospital) },
                        modifier = Modifier.testTag("hospital_detail_edit_button"),
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.hosp_edit_button))
                    }
                }
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = NavyPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = PureWhite.copy(alpha = 0.16f),
                            modifier = Modifier.size(60.dp),
                        ) {
                            if (!hospital.logoUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = hospital.logoUri,
                                    contentDescription = hospital.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.LocalHospital, contentDescription = null, tint = PureWhite, modifier = Modifier.size(30.dp))
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = hospital.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = hospital.id.ifBlank { hospital.hospitalCode },
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                color = PureWhite.copy(alpha = 0.85f),
                            )
                            StatusPillCustom(
                                label = status.label.uppercase(),
                                containerColor = pillBg,
                                contentColor = pillFg,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.hosp_section_info)) }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InfoRow(stringResource(R.string.hosp_reg_number_label), hospital.registrationNumber.orEmpty().ifBlank { "—" })
                        InfoRow(stringResource(R.string.hosp_type_label), hospital.parsedType().label)
                        InfoRow(stringResource(R.string.hosp_email_label), hospital.email.orEmpty().ifBlank { "—" })
                        InfoRow(stringResource(R.string.hosp_mobile_label), hospital.officialMobile.orEmpty().ifBlank { "—" })
                        InfoRow(stringResource(R.string.hosp_contact_person_label), hospital.contactPerson.orEmpty().ifBlank { "—" })
                        InfoRow(
                            stringResource(R.string.hosp_address_label),
                            listOfNotNull(hospital.address, hospital.city, hospital.district, hospital.state, hospital.pinCode)
                                .filter { it.isNotBlank() }
                                .joinToString(", ")
                                .ifBlank { "—" },
                        )
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.hosp_section_admin)) }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!hospital.hasInitialAdmin()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = NavyPrimary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.hosp_admin_missing_title),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = stringResource(R.string.hosp_admin_missing_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Button(
                                onClick = onCreateAdminClicked,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("create_initial_admin_button"),
                            ) {
                                Text(stringResource(R.string.hosp_create_admin_button))
                            }
                        } else {
                            val adminStatus = hospital.parsedAdminStatus() ?: AdminAccountStatus.PENDING_BACKEND
                            val (aBg, aFg) = when (adminStatus) {
                                AdminAccountStatus.ACTIVE -> StatusVerifiedBg to StatusVerifiedFg
                                AdminAccountStatus.INACTIVE -> StatusErrorBg to StatusErrorFg
                                AdminAccountStatus.RESET_REQUIRED -> StatusWarningBg to StatusWarningFg
                                AdminAccountStatus.PENDING_BACKEND -> StatusReadyBg to StatusReadyFg
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = hospital.primaryAdminName.orEmpty().ifBlank { stringResource(R.string.role_hospital_admin) },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                StatusPillCustom(
                                    label = adminStatus.label.uppercase(),
                                    containerColor = aBg,
                                    contentColor = aFg,
                                )
                            }
                            InfoRow(stringResource(R.string.hosp_admin_userid_label), hospital.primaryAdminUserId.orEmpty().ifBlank { "—" })
                            InfoRow(stringResource(R.string.hosp_admin_email_label), hospital.primaryAdminEmail.orEmpty().ifBlank { "—" })
                            InfoRow(stringResource(R.string.hosp_admin_mobile_label), hospital.primaryAdminMobile.orEmpty().ifBlank { "—" })
                            if (hospital.mustChangePasswordOnFirstLogin) {
                                StatusPillCustom(
                                    label = stringResource(R.string.hosp_force_pwd_change_badge),
                                    containerColor = StatusWarningBg,
                                    contentColor = StatusWarningFg,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val isCurrentlyInactive = adminStatus == AdminAccountStatus.INACTIVE
                                OutlinedButton(
                                    onClick = { onToggleAdminActive(isCurrentlyInactive) },
                                    enabled = !isActionInProgress,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("toggle_admin_active_button"),
                                ) {
                                    Text(
                                        stringResource(
                                            if (isCurrentlyInactive) R.string.hosp_activate_button else R.string.hosp_deactivate_button,
                                        ),
                                    )
                                }
                                OutlinedButton(
                                    onClick = onResetAdminClicked,
                                    enabled = !isActionInProgress,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("reset_admin_access_button"),
                                ) {
                                    Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.hosp_admin_reset_button))
                                }
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_section_on_hospital)) }

            item {
                val subStatus = hospital.parsedSubscriptionStatus()
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (subStatus == null) {
                            Text(
                                text = stringResource(R.string.sub_none_assigned_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.sub_none_assigned_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onAssignSubscriptionClicked,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("detail_assign_subscription_button"),
                            ) {
                                Text(stringResource(R.string.sub_assign_button))
                            }
                        } else {
                            val (sBg, sFg) = com.example.presentation.subscriptions.subscriptionStatusColors(subStatus)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = hospital.subscriptionPlanName.orEmpty().ifBlank { stringResource(R.string.sub_detail_title) },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                StatusPillCustom(
                                    label = subStatus.label.uppercase(),
                                    containerColor = sBg,
                                    contentColor = sFg,
                                )
                            }
                            hospital.subscriptionExpiryAt?.let { expiry ->
                                InfoRow(
                                    stringResource(R.string.sub_expiry_date_label),
                                    com.example.domain.usecase.SubscriptionAccessPolicy.formatTimestampToIsoUtc(expiry),
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onViewSubscriptionClicked,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_manage_subscription_button"),
                                ) {
                                    Text(stringResource(R.string.sub_manage_button))
                                }
                                OutlinedButton(
                                    onClick = onViewSubscriptionHistoryClicked,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_subscription_history_button"),
                                ) {
                                    Text(stringResource(R.string.sub_history_button))
                                }
                            }
                            OutlinedButton(
                                onClick = onAssignSubscriptionClicked,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("detail_assign_subscription_button"),
                            ) {
                                Text(stringResource(R.string.sub_assign_button))
                            }
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.hosp_section_lifecycle)) }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (status != HospitalStatus.ACTIVE) {
                                Button(
                                    onClick = { pendingHospitalStatus = HospitalStatus.ACTIVE },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_activate_button"),
                                ) {
                                    Text(stringResource(R.string.hosp_activate_button))
                                }
                            }
                            if (status != HospitalStatus.INACTIVE) {
                                OutlinedButton(
                                    onClick = { pendingHospitalStatus = HospitalStatus.INACTIVE },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_deactivate_button"),
                                ) {
                                    Text(stringResource(R.string.hosp_deactivate_button))
                                }
                            }
                            if (status != HospitalStatus.SUSPENDED) {
                                OutlinedButton(
                                    onClick = { pendingHospitalStatus = HospitalStatus.SUSPENDED },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("detail_suspend_button"),
                                ) {
                                    Text(stringResource(R.string.hosp_suspend_button), color = StatusErrorFg)
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        InfoRow(stringResource(R.string.hosp_reg_date_label), hospital.registrationDateIso.orEmpty().ifBlank { "—" })
                        InfoRow(
                            stringResource(R.string.hosp_last_updated_label),
                            DateTimeUtils.formatTimestamp(hospital.updatedAt),
                        )
                    }
                }
            }

            joiningProbationStats?.let { stats ->
                item { SectionHeader(title = stringResource(R.string.jp_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_jp_stats_card")) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            InfoRow(stringResource(R.string.jp_stat_new_joinings), stats.totalNewJoinings.toString())
                            InfoRow(stringResource(R.string.jp_stat_checklist_pending), stats.joiningChecklistPending.toString())
                            InfoRow(stringResource(R.string.jp_stat_on_probation), stats.employeesOnProbation.toString())
                            InfoRow(stringResource(R.string.jp_stat_confirmation_due), stats.confirmationDue.toString())
                            InfoRow(stringResource(R.string.jp_stat_extended), stats.probationExtended.toString())
                            InfoRow(stringResource(R.string.jp_stat_confirmed), stats.confirmedEmployees.toString())
                        }
                    }
                }
            }

            if (shiftAggregateStats != null) {
                item { SectionHeader(title = stringResource(R.string.shift_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_shift_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.shift_stat_total), shiftAggregateStats.totalShifts.toString())
                            InfoRow(stringResource(R.string.shift_stat_active), shiftAggregateStats.activeShifts.toString())
                            InfoRow(stringResource(R.string.shift_stat_inactive), shiftAggregateStats.inactiveShifts.toString())
                            InfoRow(stringResource(R.string.shift_stat_departments), shiftAggregateStats.departmentCountWithShifts.toString())
                        }
                    }
                }
            }

            if (shiftAssignmentStats != null) {
                item { SectionHeader(title = stringResource(R.string.sa_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_shift_assignment_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.shift_stat_total), shiftAssignmentStats.totalAssignments.toString())
                            InfoRow(stringResource(R.string.shift_stat_active), shiftAssignmentStats.activeAssignments.toString())
                            InfoRow(stringResource(R.string.sa_status_cancelled), shiftAssignmentStats.cancelledAssignments.toString())
                            InfoRow(stringResource(R.string.sa_status_completed), shiftAssignmentStats.completedAssignments.toString())
                            InfoRow(stringResource(R.string.sa_stat_scheduled_emps), shiftAssignmentStats.employeesScheduled.toString())
                        }
                    }
                }
            }

            if (calendarStats != null) {
                item { SectionHeader(title = stringResource(R.string.cal_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_calendar_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.cal_stat_total_holidays), calendarStats.totalHolidays.toString())
                            InfoRow(stringResource(R.string.cal_stat_active_holidays), calendarStats.activeHolidays.toString())
                            InfoRow(stringResource(R.string.cal_stat_recurring), calendarStats.recurringHolidays.toString())
                            InfoRow(stringResource(R.string.cal_stat_policies), calendarStats.activeWeeklyOffPolicies.toString())
                            InfoRow(stringResource(R.string.cal_stat_rotations), calendarStats.activeRotationPatterns.toString())
                            InfoRow(stringResource(R.string.cal_stat_exceptions), calendarStats.totalExceptions.toString())
                        }
                    }
                }
            }

            if (dutyRosterStats != null) {
                item { SectionHeader(title = stringResource(R.string.dr_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_duty_roster_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.dr_stat_total_rosters), dutyRosterStats.totalRosters.toString())
                            InfoRow(stringResource(R.string.dr_stat_draft), dutyRosterStats.draftRosters.toString())
                            InfoRow(stringResource(R.string.dr_stat_published), dutyRosterStats.publishedRosters.toString())
                            InfoRow(stringResource(R.string.dr_stat_archived), dutyRosterStats.archivedRosters.toString())
                            InfoRow(stringResource(R.string.dr_stat_duties), dutyRosterStats.totalDutyAssignments.toString())
                            InfoRow(stringResource(R.string.dr_stat_staff), dutyRosterStats.totalEmployeesScheduled.toString())
                            InfoRow(stringResource(R.string.dr_stat_conflicts), dutyRosterStats.pendingConflictReviews.toString())
                        }
                    }
                }
            }

            if (staffingStats != null) {
                item { SectionHeader(title = stringResource(R.string.stf_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_staffing_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.stf_stat_requirements), staffingStats.totalRequirements.toString())
                            InfoRow(stringResource(R.string.stf_stat_open_alerts), staffingStats.totalOpenAlerts.toString())
                            InfoRow(stringResource(R.string.stf_stat_critical), staffingStats.criticalAlerts.toString())
                            InfoRow(stringResource(R.string.stf_stat_high), staffingStats.highAlerts.toString())
                            InfoRow(stringResource(R.string.stf_stat_resolved), staffingStats.resolvedAlerts.toString())
                            InfoRow(stringResource(R.string.stf_stat_pending_rpl), staffingStats.pendingReplacements.toString())
                            InfoRow(stringResource(R.string.stf_stat_completed_rpl), staffingStats.completedReplacements.toString())
                        }
                    }
                }
            }

            if (attendanceStats != null) {
                item { SectionHeader(title = stringResource(R.string.att_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_attendance_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.att_stat_total_today), attendanceStats.totalRecordsToday.toString())
                            InfoRow(stringResource(R.string.att_metric_present), attendanceStats.presentToday.toString())
                            InfoRow(stringResource(R.string.att_metric_late), attendanceStats.lateToday.toString())
                            InfoRow(stringResource(R.string.att_metric_incomplete), attendanceStats.incompleteToday.toString())
                            InfoRow(stringResource(R.string.att_metric_pending_val), attendanceStats.pendingValidation.toString())
                            InfoRow(stringResource(R.string.att_metric_pending_outdoor), attendanceStats.pendingOutdoorDuty.toString())
                            InfoRow(stringResource(R.string.att_stat_active_locations), attendanceStats.activeLocations.toString())
                        }
                    }
                }
            }

            if (attendanceCorrectionStats != null) {
                item { SectionHeader(title = stringResource(R.string.acr_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_correction_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.acr_metric_total), attendanceCorrectionStats.totalRequests.toString())
                            InfoRow(stringResource(R.string.acr_metric_pending_hr), attendanceCorrectionStats.pendingHrVerification.toString())
                            InfoRow(stringResource(R.string.acr_metric_pending_admin), attendanceCorrectionStats.pendingAdminApproval.toString())
                            InfoRow(stringResource(R.string.acr_metric_approved), attendanceCorrectionStats.approvedRequests.toString())
                            InfoRow(stringResource(R.string.acr_metric_applied), attendanceCorrectionStats.appliedCorrections.toString())
                            InfoRow(stringResource(R.string.acr_metric_rejected), attendanceCorrectionStats.rejectedRequests.toString())
                            InfoRow(stringResource(R.string.acr_metric_failed), attendanceCorrectionStats.failedApplications.toString())
                        }
                    }
                }
            }

            if (leaveStats != null) {
                item { SectionHeader(title = stringResource(R.string.lv_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_leave_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.lv_kpi_on_leave_today), leaveStats.onLeaveToday.toString())
                            InfoRow(stringResource(R.string.lv_kpi_pending_hr), leaveStats.pendingHrVerification.toString())
                            InfoRow(stringResource(R.string.lv_kpi_pending_admin), leaveStats.pendingAdminApproval.toString())
                            InfoRow(stringResource(R.string.lv_kpi_approved_month), leaveStats.approvedThisMonth.toString())
                            InfoRow(stringResource(R.string.lv_rejected), leaveStats.rejectedRequests.toString())
                            InfoRow(stringResource(R.string.lv_kpi_emergency), leaveStats.emergencyRequests.toString())
                            InfoRow(stringResource(R.string.lv_kpi_unpaid), leaveStats.unpaidRequests.toString())
                            InfoRow(stringResource(R.string.lv_stat_active_policies), leaveStats.activePolicies.toString())
                        }
                    }
                }
            }

            if (overtimeStats != null) {
                item { SectionHeader(title = stringResource(R.string.ot_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_overtime_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.ot_kpi_total), overtimeStats.totalRequests.toString())
                            InfoRow(stringResource(R.string.lv_kpi_pending_hr), overtimeStats.pendingHrVerification.toString())
                            InfoRow(stringResource(R.string.lv_kpi_pending_admin), overtimeStats.pendingAdminApproval.toString())
                            InfoRow(stringResource(R.string.lv_approved), overtimeStats.approvedRequests.toString())
                            InfoRow(stringResource(R.string.lv_rejected), overtimeStats.rejectedRequests.toString())
                            InfoRow(stringResource(R.string.ot_kpi_approved_hours), com.example.domain.usecase.OvertimeManagementPolicy.formatMinutesLong(overtimeStats.approvedMinutesTotal))
                            InfoRow(stringResource(R.string.lv_stat_active_policies), overtimeStats.activePolicies.toString())
                        }
                    }
                }
            }

            if (outdoorDutyStats != null) {
                item { SectionHeader(title = stringResource(R.string.od_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_outdoor_duty_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.od_kpi_total), outdoorDutyStats.totalRequests.toString())
                            InfoRow(stringResource(R.string.od_kpi_pending_hr), outdoorDutyStats.pendingHrVerification.toString())
                            InfoRow(stringResource(R.string.od_kpi_pending_admin), outdoorDutyStats.pendingAdminApproval.toString())
                            InfoRow(stringResource(R.string.od_kpi_approved), outdoorDutyStats.approvedDuties.toString())
                            InfoRow(stringResource(R.string.od_kpi_active), outdoorDutyStats.activeDuties.toString())
                            InfoRow(stringResource(R.string.od_kpi_completed), outdoorDutyStats.completedDuties.toString())
                            InfoRow(stringResource(R.string.od_kpi_incomplete), outdoorDutyStats.incompleteDuties.toString())
                            InfoRow(stringResource(R.string.od_kpi_rejected), outdoorDutyStats.rejectedRequests.toString())
                        }
                    }
                }
            }

            if (payrollStats != null) {
                item { SectionHeader(title = stringResource(R.string.pay_super_admin_agg_title)) }
                item {
                    FoundationCard(modifier = Modifier.testTag("super_admin_payroll_stats_card")) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoRow(stringResource(R.string.pay_stat_periods), payrollStats.totalPeriods.toString())
                            InfoRow(stringResource(R.string.pay_stat_runs), payrollStats.totalRuns.toString())
                            InfoRow(stringResource(R.string.pay_stat_draft_runs), payrollStats.draftRuns.toString())
                            InfoRow(stringResource(R.string.pay_stat_pending_runs), payrollStats.pendingApprovalRuns.toString())
                            InfoRow(stringResource(R.string.pay_stat_finalized_runs), payrollStats.finalizedRuns.toString())
                            InfoRow(stringResource(R.string.pay_stat_components), payrollStats.activeComponents.toString())
                            InfoRow(stringResource(R.string.pay_stat_structures), payrollStats.activeStructures.toString())
                            InfoRow(stringResource(R.string.pay_stat_on_hold), payrollStats.employeesOnHold.toString())
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.hosp_section_activity)) }

            item {
                when (auditLogsState) {
                    is UiState.Loading -> {
                        FoundationCard {
                            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.hosp_loading))
                            }
                        }
                    }
                    is UiState.Error -> {
                        FoundationCard {
                            Text(auditLogsState.message, color = StatusErrorFg, modifier = Modifier.padding(16.dp))
                        }
                    }
                    is UiState.Success -> {
                        if (auditLogsState.data.isEmpty()) {
                            FoundationCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = stringResource(R.string.hosp_empty_activity),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            FoundationCard {
                                Column {
                                    auditLogsState.data.forEachIndexed { idx, log ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(log.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                            Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                text = DateTimeUtils.formatTimestamp(log.createdAt),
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

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.58f),
        )
    }
}
