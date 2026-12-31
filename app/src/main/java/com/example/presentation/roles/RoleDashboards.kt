package com.example.presentation.roles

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
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.models.HospitalAdminDashboardStats
import com.example.models.UnifiedAuthSession
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.WorkOutline
import com.example.models.EmployeeFilter
import com.example.models.OrgDashboardMetrics
import com.example.models.OrgFilter
import com.example.utils.DateTimeUtils
import com.example.utils.SecuritySanitizer

@Composable
fun HospitalAdminDashboardScreen(
    session: UnifiedAuthSession,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
    modifier: Modifier = Modifier,
    dashboardStatsState: UiState<HospitalAdminDashboardStats>? = null,
    onRefreshStatsClicked: () -> Unit = {},
    onCreateHrClicked: () -> Unit = {},
    onManageHrClicked: () -> Unit = {},
    orgMetricsState: UiState<OrgDashboardMetrics>? = null,
    onOpenDepartments: (OrgFilter) -> Unit = {},
    onOpenDesignations: (departmentId: String?) -> Unit = {},
    onOpenEmployees: (EmployeeFilter) -> Unit = {},
    onOpenDocuments: () -> Unit = {},
    onOpenJoiningProbation: () -> Unit = {},
    onOpenShifts: () -> Unit = {},
    onOpenShiftAssignments: () -> Unit = {},
    onOpenCalendar: () -> Unit = {},
    onOpenDutyRoster: () -> Unit = {},
    onOpenStaffing: () -> Unit = {},
    onOpenAttendance: () -> Unit = {},
    onOpenAttendanceCorrections: () -> Unit = {},
    onOpenLeave: () -> Unit = {},
    onOpenOvertime: () -> Unit = {},
    onOpenOutdoorDuty: () -> Unit = {},
    onOpenPayroll: () -> Unit = {},
    onOpenSalarySlips: () -> Unit = {},
    onOpenLoans: () -> Unit = {},
    onOpenExit: () -> Unit = {},
    onOpenEss: () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("hospital_admin_dashboard_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                WorkspaceHeroCard(
                    icon = Icons.Outlined.LocalHospital,
                    badgeLabel = stringResource(R.string.auth_role_hospital_admin),
                    title = stringResource(R.string.auth_dash_hospital_admin_title),
                    subtitle = session.hospitalName ?: session.hospitalId.orEmpty(),
                )
            }

            // Phase 6: Dynamic Firestore statistics & Quick Actions
            if (dashboardStatsState != null) {
                item {
                    SectionHeader(title = stringResource(R.string.hr_dashboard_metrics_title))
                }
                item {
                    when (dashboardStatsState) {
                        is UiState.Loading -> FoundationCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.hr_loading))
                            }
                        }
                        is UiState.Error -> FoundationCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(dashboardStatsState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onClick = onRefreshStatsClicked, modifier = Modifier.height(48.dp)) {
                                    Text(stringResource(R.string.sa_refresh_button))
                                }
                            }
                        }
                        is UiState.Success -> {
                            val stats = dashboardStatsState.data
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AdminMetricCard(
                                        icon = Icons.Outlined.Badge,
                                        label = stringResource(R.string.hr_metric_total_employees),
                                        value = stats.totalEmployees.toString(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onOpenEmployees(EmployeeFilter.ALL) }
                                            .testTag("hospital_admin_total_employees_card"),
                                    )
                                    AdminMetricCard(
                                        icon = Icons.Outlined.Groups,
                                        label = stringResource(R.string.hr_metric_total_hr),
                                        value = stats.totalHrAccounts.toString(),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AdminMetricCard(
                                        icon = Icons.Outlined.CheckCircle,
                                        label = stringResource(R.string.hr_metric_active_hr),
                                        value = stats.activeHrAccounts.toString(),
                                        modifier = Modifier.weight(1f),
                                    )
                                    AdminMetricCard(
                                        icon = Icons.Outlined.PauseCircle,
                                        label = stringResource(R.string.hr_metric_inactive_hr),
                                        value = stats.inactiveHrAccounts.toString(),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                // HR Account Status Summary
                                FoundationCard {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.hr_status_overview_label),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusPillCustom(
                                                label = "${stats.activeHrAccounts} ON",
                                                containerColor = StatusVerifiedBg,
                                                contentColor = StatusVerifiedFg,
                                            )
                                            if (stats.pendingBackendHrAccounts > 0) {
                                                StatusPillCustom(
                                                    label = "${stats.pendingBackendHrAccounts} PEND",
                                                    containerColor = StatusWarningBg,
                                                    contentColor = StatusWarningFg,
                                                )
                                            }
                                            if (stats.inactiveHrAccounts > 0) {
                                                StatusPillCustom(
                                                    label = "${stats.inactiveHrAccounts} OFF",
                                                    containerColor = StatusErrorBg,
                                                    contentColor = StatusErrorFg,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.hr_quick_actions_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = onCreateHrClicked,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("hospital_admin_create_hr_button"),
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.hr_quick_create_hr))
                                }
                                OutlinedButton(
                                    onClick = onManageHrClicked,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("hospital_admin_manage_hr_button"),
                                ) {
                                    Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.hr_quick_manage_hr))
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenEmployees(EmployeeFilter.ALL) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_manage_employees_button"),
                            ) {
                                Icon(Icons.Outlined.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.emp_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenDocuments,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_manage_documents_button"),
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.doc_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenJoiningProbation,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_joining_probation_button"),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.jp_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenShifts,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_shifts_button"),
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.shift_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenShiftAssignments,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_shift_assignments_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.sa_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenCalendar,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_calendar_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.cal_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenDutyRoster,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_duty_roster_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.dr_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenStaffing,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_staffing_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.stf_manage_action))
                            }
                            Button(
                                onClick = onOpenAttendance,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_attendance_button"),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.att_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenAttendanceCorrections,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_corrections_button"),
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.acr_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenLeave,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_leave_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.lv_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenOvertime,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_overtime_button"),
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ot_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenOutdoorDuty,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_outdoor_duty_button"),
                            ) {
                                Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.od_manage_action))
                            }
                            Button(
                                onClick = onOpenPayroll,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_payroll_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.pay_manage_action))
                            }
                            Button(
                                onClick = onOpenSalarySlips,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_salary_slips_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.slip_admin_action))
                            }
                            OutlinedButton(
                                onClick = onOpenLoans,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_loans_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ln_admin_action))
                            }
                            OutlinedButton(
                                onClick = onOpenExit,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_exit_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ex_dashboard_card_title))
                            }
                            Button(
                                onClick = onOpenEss,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hospital_admin_ess_button"),
                            ) {
                                Icon(Icons.Outlined.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ess_admin_action))
                            }
                        }
                    }
                }

                if (dashboardStatsState is UiState.Success) {
                    val stats = dashboardStatsState.data
                    item {
                        SectionHeader(title = stringResource(R.string.hr_recent_employees_title))
                    }
                    item {
                        FoundationCard {
                            if (stats.recentlyAddedEmployees.isEmpty()) {
                                EmptyDashRow(Icons.Outlined.PersonAdd, stringResource(R.string.hr_recent_employees_empty))
                            } else {
                                Column {
                                    stats.recentlyAddedEmployees.forEachIndexed { idx, emp ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column {
                                                Text(emp.fullName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(emp.employeeCode, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            StatusPillCustom(
                                                label = emp.employmentStatus,
                                                containerColor = StatusVerifiedBg,
                                                contentColor = StatusVerifiedFg,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SectionHeader(title = stringResource(R.string.hr_recent_activities_title))
                    }
                    item {
                        FoundationCard {
                            if (stats.recentHrActivities.isEmpty()) {
                                EmptyDashRow(Icons.Outlined.History, stringResource(R.string.hr_recent_activities_empty))
                            } else {
                                Column {
                                    stats.recentHrActivities.forEachIndexed { idx, log ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(log.action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                                Text(DateTimeUtils.formatTimestamp(log.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (orgMetricsState != null) {
                item {
                    SectionHeader(title = stringResource(R.string.org_dashboard_section_title))
                }
                item {
                    OrgMetricsSection(
                        metricsState = orgMetricsState,
                        canManageDepartments = true,
                        canManageDesignations = true,
                        onOpenDepartments = onOpenDepartments,
                        onOpenDesignations = onOpenDesignations,
                    )
                }
            }

            item {
                SessionAndSecurityCard(
                    session = session,
                    scopeNote = stringResource(R.string.auth_scope_hospital_admin),
                    onChangePasswordClicked = onChangePasswordClicked,
                    onRevalidateClicked = onRevalidateClicked,
                    onLogoutClicked = onLogoutClicked,
                )
            }
        }
    }
}

@Composable
fun HrDashboardScreen(
    session: UnifiedAuthSession,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
    modifier: Modifier = Modifier,
    orgMetricsState: UiState<OrgDashboardMetrics>? = null,
    canManageDepartments: Boolean = false,
    canManageDesignations: Boolean = false,
    onOpenDepartments: (OrgFilter) -> Unit = {},
    onOpenDesignations: (departmentId: String?) -> Unit = {},
    canManageEmployees: Boolean = false,
    onOpenEmployees: (EmployeeFilter) -> Unit = {},
    canManageDocuments: Boolean = false,
    onOpenDocuments: () -> Unit = {},
    canManageJoiningProbation: Boolean = false,
    onOpenJoiningProbation: () -> Unit = {},
    canManageShifts: Boolean = false,
    onOpenShifts: () -> Unit = {},
    onOpenShiftAssignments: () -> Unit = {},
    canManageCalendar: Boolean = false,
    onOpenCalendar: () -> Unit = {},
    onOpenDutyRoster: () -> Unit = {},
    canManageStaffing: Boolean = false,
    onOpenStaffing: () -> Unit = {},
    canManageAttendance: Boolean = false,
    onOpenAttendance: () -> Unit = {},
    canManageCorrections: Boolean = false,
    onOpenAttendanceCorrections: () -> Unit = {},
    canManageLeave: Boolean = false,
    onOpenLeave: () -> Unit = {},
    canManageOvertime: Boolean = false,
    onOpenOvertime: () -> Unit = {},
    canManageOutdoorDuty: Boolean = false,
    onOpenOutdoorDuty: () -> Unit = {},
    canManagePayroll: Boolean = false,
    onOpenPayroll: () -> Unit = {},
    canManageSalarySlips: Boolean = false,
    onOpenSalarySlips: () -> Unit = {},
    canManageLoans: Boolean = false,
    onOpenLoans: () -> Unit = {},
    canManageExit: Boolean = false,
    onOpenExit: () -> Unit = {},
    canManageEss: Boolean = false,
    onOpenEss: () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("hr_dashboard_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                WorkspaceHeroCard(
                    icon = Icons.Outlined.Groups,
                    badgeLabel = stringResource(R.string.auth_role_hr),
                    title = stringResource(R.string.auth_dash_hr_title),
                    subtitle = session.hospitalName ?: session.hospitalId.orEmpty(),
                )
            }
            if ((canManageDepartments || canManageDesignations) && orgMetricsState != null) {
                item {
                    SectionHeader(title = stringResource(R.string.org_dashboard_section_title))
                }
                item {
                    OrgMetricsSection(
                        metricsState = orgMetricsState,
                        canManageDepartments = canManageDepartments,
                        canManageDesignations = canManageDesignations,
                        onOpenDepartments = onOpenDepartments,
                        onOpenDesignations = onOpenDesignations,
                    )
                }
            }
            if (canManageEmployees) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.emp_list_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = { onOpenEmployees(EmployeeFilter.ALL) },
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_employees_button"),
                            ) {
                                Icon(Icons.Outlined.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.emp_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageDocuments) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.doc_dashboard_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenDocuments,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_documents_button"),
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.doc_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageJoiningProbation) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.jp_dashboard_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenJoiningProbation,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_joining_probation_button"),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.jp_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageShifts) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.shift_dashboard_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenShifts,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_shifts_button"),
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.shift_manage_action))
                            }
                            OutlinedButton(
                                onClick = onOpenShiftAssignments,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_shift_assignments_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.sa_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageCalendar) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.cal_workspace_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenCalendar,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_calendar_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.cal_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageShifts) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.dr_workspace_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenDutyRoster,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_duty_roster_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.dr_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageStaffing) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.stf_workspace_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenStaffing,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_staffing_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.stf_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageAttendance) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.att_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenAttendance,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_attendance_button"),
                            ) {
                                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.att_manage_action))
                            }
                            if (canManageCorrections) {
                                OutlinedButton(
                                    onClick = onOpenAttendanceCorrections,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("hr_manage_corrections_button"),
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.acr_manage_action))
                                }
                            }
                        }
                    }
                }
            }
            if (canManageLeave) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.lv_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenLeave,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_leave_button"),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.lv_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageOvertime) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ot_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenOvertime,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_overtime_button"),
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ot_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageOutdoorDuty) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.od_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenOutdoorDuty,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_outdoor_duty_button"),
                            ) {
                                Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.od_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManagePayroll) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.pay_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenPayroll,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_payroll_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.pay_manage_action))
                            }
                        }
                    }
                }
            }
            if (canManageSalarySlips) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.slip_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenSalarySlips,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_salary_slips_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.slip_admin_action))
                            }
                        }
                    }
                }
            }
            if (canManageLoans) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ln_admin_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenLoans,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_loans_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ln_admin_action))
                            }
                        }
                    }
                }
            }
            if (canManageExit) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ex_title_admin),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onOpenExit,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_exit_button"),
                            ) {
                                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ex_dashboard_card_title))
                            }
                        }
                    }
                }
            }
            if (canManageEss) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ess_dashboard_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Button(
                                onClick = onOpenEss,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("hr_manage_ess_button"),
                            ) {
                                Icon(Icons.Outlined.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.ess_hr_action))
                            }
                        }
                    }
                }
            }
            item {
                SessionAndSecurityCard(
                    session = session,
                    scopeNote = stringResource(R.string.hr_role_restricted_scope_note),
                    onChangePasswordClicked = onChangePasswordClicked,
                    onRevalidateClicked = onRevalidateClicked,
                    onLogoutClicked = onLogoutClicked,
                )
            }
        }
    }
}

@Composable
fun EmployeeDashboardScreen(
    session: UnifiedAuthSession,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMyDocuments: () -> Unit = {},
    onOpenMyIdCard: () -> Unit = {},
    onOpenMyShiftSchedule: () -> Unit = {},
    onOpenMyCalendar: () -> Unit = {},
    onOpenMyDutyRoster: () -> Unit = {},
    onOpenMyReplacements: () -> Unit = {},
    todayShiftSummary: String? = null,
    onOpenMyAttendance: () -> Unit = {},
    onOpenMyCorrections: () -> Unit = {},
    onOpenMyLeave: () -> Unit = {},
    onOpenMyOvertime: () -> Unit = {},
    onOpenMyOutdoorDuty: () -> Unit = {},
    onOpenMySalary: () -> Unit = {},
    onOpenMySalarySlips: () -> Unit = {},
    onOpenMyLoans: () -> Unit = {},
    onOpenMyExit: () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("employee_dashboard_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                WorkspaceHeroCard(
                    icon = Icons.Outlined.Badge,
                    badgeLabel = stringResource(R.string.auth_role_employee),
                    title = stringResource(R.string.auth_dash_employee_title),
                    subtitle = session.displayLabel,
                )
            }
            item {
                FoundationCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.doc_self_service_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onOpenMyDocuments,
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("employee_my_documents_button"),
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.doc_my_documents_action))
                            }
                            OutlinedButton(
                                onClick = onOpenMyIdCard,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("employee_my_id_card_button"),
                            ) {
                                Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.id_my_card_action))
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenMyShiftSchedule,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_shift_schedule_button"),
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.sa_emp_schedule_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyCalendar,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_calendar_button"),
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.cal_emp_calendar_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyDutyRoster,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_duty_roster_button"),
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.dr_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyReplacements,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_replacements_button"),
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.stf_employee_action))
                        }
                        if (!todayShiftSummary.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag("employee_today_shift_banner"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = stringResource(R.string.att_emp_dash_today_shift, todayShiftSummary),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = onOpenMyAttendance,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_attendance_button"),
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.att_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyCorrections,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_corrections_button"),
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.acr_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyLeave,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_leave_button"),
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.lv_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyOvertime,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_overtime_button"),
                        ) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ot_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyOutdoorDuty,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_outdoor_duty_button"),
                        ) {
                            Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.od_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMySalary,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_salary_button"),
                        ) {
                            Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.pay_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMySalarySlips,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_salary_slips_button"),
                        ) {
                            Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.slip_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyLoans,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_loans_button"),
                        ) {
                            Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ln_emp_action))
                        }
                        OutlinedButton(
                            onClick = onOpenMyExit,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("employee_my_exit_button"),
                        ) {
                            Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ex_title_employee))
                        }
                    }
                }
            }
            item {
                SessionAndSecurityCard(
                    session = session,
                    scopeNote = stringResource(R.string.auth_scope_employee),
                    onChangePasswordClicked = onChangePasswordClicked,
                    onRevalidateClicked = onRevalidateClicked,
                    onLogoutClicked = onLogoutClicked,
                )
            }
        }
    }
}

@Composable
private fun RoleWorkspaceShell(
    icon: ImageVector,
    badgeLabel: String,
    title: String,
    subtitle: String,
    scopeNote: String,
    session: UnifiedAuthSession,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(testTag),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                WorkspaceHeroCard(icon = icon, badgeLabel = badgeLabel, title = title, subtitle = subtitle)
            }
            item {
                SessionAndSecurityCard(
                    session = session,
                    scopeNote = scopeNote,
                    onChangePasswordClicked = onChangePasswordClicked,
                    onRevalidateClicked = onRevalidateClicked,
                    onLogoutClicked = onLogoutClicked,
                )
            }
        }
    }
}

@Composable
private fun WorkspaceHeroCard(
    icon: ImageVector,
    badgeLabel: String,
    title: String,
    subtitle: String,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = NavyPrimary,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(icon, contentDescription = null, tint = PureWhite, modifier = Modifier.size(28.dp))
                StatusPillCustom(
                    label = badgeLabel.uppercase(),
                    containerColor = PureWhite.copy(alpha = 0.16f),
                    contentColor = PureWhite,
                )
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = PureWhite.copy(alpha = 0.88f))
            }
        }
    }
}

@Composable
private fun SessionAndSecurityCard(
    session: UnifiedAuthSession,
    scopeNote: String,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FoundationCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.auth_verified_session_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    StatusPillCustom(
                        label = stringResource(R.string.status_verified),
                        containerColor = StatusVerifiedBg,
                        contentColor = StatusVerifiedFg,
                    )
                }
                SessionInfoLine(stringResource(R.string.auth_user_id_label), session.normalizedUserId)
                session.hospitalId?.let { SessionInfoLine(stringResource(R.string.hosp_id_label), it) }
                session.employeeId?.let { SessionInfoLine(stringResource(R.string.auth_employee_id_label), it) }
                SessionInfoLine(stringResource(R.string.auth_session_ref_label), SecuritySanitizer.maskSessionId(session.sessionId))
                Text(
                    text = scopeNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        FoundationCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(R.string.auth_account_security_actions),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Button(
                    onClick = onChangePasswordClicked,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("role_change_password_button"),
                ) {
                    Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  ${stringResource(R.string.auth_change_pw_title)}")
                }
                OutlinedButton(
                    onClick = onRevalidateClicked,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("role_revalidate_session_button"),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  ${stringResource(R.string.sa_revalidate_button)}")
                }
                OutlinedButton(
                    onClick = onLogoutClicked,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("role_logout_button"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  ${stringResource(R.string.sa_logout_button)}")
                }
            }
        }
    }
}

@Composable
private fun AdminMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    FoundationCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun EmptyDashRow(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SessionInfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun OrgMetricsSection(
    metricsState: UiState<OrgDashboardMetrics>,
    canManageDepartments: Boolean,
    canManageDesignations: Boolean,
    onOpenDepartments: (OrgFilter) -> Unit,
    onOpenDesignations: (departmentId: String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (metricsState) {
            is UiState.Loading -> FoundationCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.org_loading), style = MaterialTheme.typography.bodySmall)
                }
            }
            is UiState.Error -> FoundationCard {
                Text(
                    text = metricsState.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp),
                )
            }
            is UiState.Success -> {
                val m = metricsState.data
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AdminMetricCard(
                        icon = Icons.Outlined.Apartment,
                        label = stringResource(R.string.org_metric_total_depts),
                        value = m.totalDepartments.toString(),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenDepartments(OrgFilter.ALL) }
                            .testTag("org_metric_total_depts_card"),
                    )
                    AdminMetricCard(
                        icon = Icons.Outlined.CheckCircle,
                        label = stringResource(R.string.org_metric_active_depts),
                        value = m.activeDepartments.toString(),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenDepartments(OrgFilter.ACTIVE) }
                            .testTag("org_metric_active_depts_card"),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AdminMetricCard(
                        icon = Icons.Outlined.PauseCircle,
                        label = stringResource(R.string.org_metric_inactive_depts),
                        value = m.inactiveDepartments.toString(),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenDepartments(OrgFilter.INACTIVE) }
                            .testTag("org_metric_inactive_depts_card"),
                    )
                    AdminMetricCard(
                        icon = Icons.Outlined.WorkOutline,
                        label = stringResource(R.string.org_metric_total_desigs),
                        value = m.totalDesignations.toString(),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenDesignations(null) }
                            .testTag("org_metric_total_desigs_card"),
                    )
                }
                if (m.departmentEmployeeCounts.isNotEmpty()) {
                    FoundationCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.org_dept_emp_breakdown_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            m.departmentEmployeeCounts.take(6).forEachIndexed { idx, row ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("${row.departmentName} (${row.departmentCode})", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "${row.employeeCount} emp • ${row.designationCount} desig",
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
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canManageDepartments) {
                OutlinedButton(
                    onClick = { onOpenDepartments(OrgFilter.ALL) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_manage_departments_button"),
                ) {
                    Icon(Icons.Outlined.Apartment, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.org_departments_title))
                }
            }
            if (canManageDesignations) {
                OutlinedButton(
                    onClick = { onOpenDesignations(null) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dashboard_manage_designations_button"),
                ) {
                    Icon(Icons.Outlined.WorkOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.org_designations_title))
                }
            }
        }
    }
}
