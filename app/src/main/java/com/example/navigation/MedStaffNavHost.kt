package com.example.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.core.AppContainer
import com.example.models.UnifiedAuthGateState
import com.example.models.UserRole
import com.example.presentation.auth.ChangePasswordDialog
import com.example.presentation.auth.ForcePasswordChangeScreen
import com.example.presentation.auth.LanguageTogglePill
import com.example.presentation.auth.SuperAdminAuthViewModel
import com.example.presentation.auth.UnauthorizedAccessScreen
import com.example.presentation.auth.UnifiedAuthViewModel
import com.example.presentation.auth.UnifiedLoginScreen
import com.example.presentation.dashboard.SuperAdminDashboardScreen
import com.example.presentation.dashboard.SuperAdminDashboardViewModel
import com.example.presentation.foundation.FoundationViewModel
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.presentation.hospitals.AdminWorkspaceScreen
import com.example.presentation.hospitals.CreateHospitalAdminDialog
import com.example.presentation.hospitals.HospitalDetailScreen
import com.example.presentation.hospitals.HospitalManagementScreen
import com.example.presentation.hospitals.HospitalManagementViewModel
import com.example.presentation.hospitals.HospitalRegistrationScreen
import com.example.presentation.hospitals.OneTimeCredentialHandoffDialog
import com.example.presentation.hr.CreateHrScreen
import com.example.presentation.hr.EditHrScreen
import com.example.presentation.hr.HrActivityHistoryScreen
import com.example.presentation.hr.HrManagementScreen
import com.example.presentation.hr.HrManagementViewModel
import com.example.presentation.hr.HrOneTimeCredentialDialog
import com.example.presentation.hr.HrPermissionsScreen
import com.example.presentation.hr.HrProfileScreen
import com.example.presentation.hr.HrWorkspaceScreen
import com.example.presentation.documents.DocumentIdCardViewModel
import com.example.presentation.documents.DocumentWorkspaceHost
import com.example.presentation.documents.DocumentWorkspaceScreen
import com.example.presentation.joining.JoiningProbationScreen
import com.example.presentation.joining.JoiningProbationViewModel
import com.example.presentation.joining.JoiningProbationWorkspaceHost
import com.example.presentation.shifts.ShiftManagementViewModel
import com.example.presentation.shifts.ShiftUiEvent
import com.example.presentation.shifts.ShiftWorkspaceHost
import com.example.presentation.shifts.ShiftWorkspaceScreen
import com.example.presentation.shiftassignments.ShiftAssignmentScreen
import com.example.presentation.shiftassignments.ShiftAssignmentUiEvent
import com.example.presentation.shiftassignments.ShiftAssignmentViewModel
import com.example.presentation.shiftassignments.ShiftAssignmentWorkspaceHost
import com.example.models.CalendarViewTab
import com.example.presentation.calendar.CalendarOffViewModel
import com.example.presentation.calendar.CalendarScreen
import com.example.presentation.calendar.CalendarUiEvent
import com.example.presentation.calendar.CalendarWorkspaceHost
import com.example.presentation.rosters.DutyRosterScreen
import com.example.presentation.rosters.DutyRosterUiEvent
import com.example.presentation.rosters.DutyRosterViewModel
import com.example.presentation.rosters.DutyRosterWorkspaceHost
import com.example.presentation.staffing.StaffingScreen
import com.example.presentation.staffing.StaffingUiEvent
import com.example.presentation.staffing.StaffingViewModel
import com.example.presentation.staffing.StaffingWorkspaceHost
import com.example.presentation.attendance.AttendanceScreen
import com.example.presentation.attendance.AttendanceUiEvent
import com.example.presentation.attendance.AttendanceViewModel
import com.example.presentation.attendance.AttendanceWorkspaceHost
import com.example.presentation.attendance.AttendanceCorrectionViewModel
import com.example.presentation.attendance.AttendanceCorrectionWorkspaceHost
import com.example.presentation.attendance.CorrectionScreen
import com.example.presentation.attendance.CorrectionUiEvent
import com.example.presentation.leave.LeaveManagementViewModel
import com.example.presentation.leave.LeaveScreen
import com.example.presentation.leave.LeaveUiEvent
import com.example.presentation.leave.LeaveWorkspaceHost
import com.example.presentation.overtime.OvertimeManagementViewModel
import com.example.presentation.overtime.OvertimeScreen
import com.example.presentation.overtime.OvertimeWorkspaceHost
import com.example.presentation.outdoorduty.OutdoorDutyScreen
import com.example.presentation.outdoorduty.OutdoorDutyViewModel
import com.example.presentation.outdoorduty.OutdoorDutyViewModelFactory
import com.example.presentation.outdoorduty.OutdoorDutyWorkspaceHost
import com.example.presentation.payroll.PayrollScreen
import com.example.presentation.payroll.PayrollViewModel
import com.example.presentation.payroll.PayrollViewModelFactory
import com.example.presentation.payroll.PayrollWorkspaceHost
import com.example.presentation.payroll.SalarySlipScreen
import com.example.presentation.payroll.SalarySlipViewModel
import com.example.presentation.payroll.SalarySlipViewModelFactory
import com.example.presentation.payroll.SalarySlipWorkspaceHost
import com.example.repositories.SalarySlipCallerAccess
import com.example.presentation.loans.AdminLoanScreen
import com.example.presentation.loans.EmployeeLoanScreen
import com.example.presentation.loans.LoanViewModel
import com.example.presentation.loans.LoanViewModelFactory
import com.example.repositories.LoanCallerAccess
import com.example.presentation.exit.ExitWorkspaceHost
import com.example.repositories.ExitCallerAccess
import com.example.models.EssModuleKey
import com.example.presentation.ess.AdminEssWorkspaceHost
import com.example.presentation.ess.EmployeeEssWorkspaceHost
import com.example.presentation.notifications.AdminAnnouncementsHost
import com.example.presentation.reports.ReportsHost
import com.example.models.ReportCallerAccess
import com.example.presentation.employees.EmployeeDetailScreen
import com.example.presentation.employees.EmployeeFormScreen
import com.example.presentation.employees.EmployeeListScreen
import com.example.presentation.employees.EmployeeManagementViewModel
import com.example.presentation.employees.EmployeeWorkspaceScreen
import com.example.presentation.org.DepartmentDetailScreen
import com.example.presentation.org.DepartmentFormScreen
import com.example.presentation.org.DepartmentListScreen
import com.example.presentation.org.DesignationDetailScreen
import com.example.presentation.org.DesignationFormScreen
import com.example.presentation.org.DesignationListScreen
import com.example.presentation.org.OrgManagementViewModel
import com.example.presentation.org.OrgWorkspaceScreen
import com.example.presentation.roles.EmployeeDashboardScreen
import com.example.presentation.roles.HospitalAdminDashboardScreen
import com.example.presentation.roles.HrDashboardScreen
import com.example.presentation.security.AuthSecurityPolicyDialog
import com.example.presentation.subscriptions.AssignSubscriptionScreen
import com.example.presentation.subscriptions.ExpiringSubscriptionsScreen
import com.example.presentation.subscriptions.SubscriptionDetailScreen
import com.example.presentation.subscriptions.SubscriptionExpiredScreen
import com.example.presentation.subscriptions.SubscriptionHistoryScreen
import com.example.presentation.subscriptions.SubscriptionPlansScreen
import com.example.presentation.subscriptions.SubscriptionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedStaffNavHost(
    container: AppContainer,
    viewModel: FoundationViewModel,
    authViewModel: SuperAdminAuthViewModel,
    unifiedAuthViewModel: UnifiedAuthViewModel,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
    val unifiedGateState by unifiedAuthViewModel.gateState.collectAsStateWithLifecycle()
    val unifiedUiState by unifiedAuthViewModel.uiState.collectAsStateWithLifecycle()
    val isAuthorized = unifiedGateState is UnifiedAuthGateState.Authorized

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (isAuthorized) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        Icon(
                            imageVector = Icons.Outlined.LocalHospital,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .padding(start = 16.dp, end = 8.dp)
                                .size(24.dp),
                        )
                    },
                    actions = {
                        LanguageTogglePill(
                            selectedLanguage = selectedLanguage,
                            onLanguageSelected = viewModel::selectLanguage,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (unifiedUiState.changePasswordDialogOpen) {
                ChangePasswordDialog(
                    uiState = unifiedUiState,
                    onCurrentPasswordChanged = unifiedAuthViewModel::onCurrentPasswordInput,
                    onNewPasswordChanged = unifiedAuthViewModel::onNewPasswordInput,
                    onConfirmPasswordChanged = unifiedAuthViewModel::onConfirmPasswordInput,
                    onSubmit = unifiedAuthViewModel::submitChangePassword,
                    onDismiss = unifiedAuthViewModel::dismissChangePasswordDialog,
                )
            }
            if (unifiedUiState.securityPolicyDialogOpen) {
                AuthSecurityPolicyDialog(
                    initialConfig = unifiedUiState.securityConfig,
                    isBusy = unifiedUiState.policySaveBusy,
                    onSave = unifiedAuthViewModel::saveSecurityPolicy,
                    onDismiss = unifiedAuthViewModel::dismissSecurityPolicyDialog,
                )
            }
            when (val gate = unifiedGateState) {
                is UnifiedAuthGateState.Checking -> {
                    StartupSessionCheckingScreen()
                }
                is UnifiedAuthGateState.Unauthenticated,
                is UnifiedAuthGateState.SessionExpired,
                -> {
                    UnifiedLoginScreen(
                        uiState = unifiedUiState,
                        gateState = gate,
                        onUserIdChanged = unifiedAuthViewModel::onUserIdChanged,
                        onPasswordChanged = unifiedAuthViewModel::onPasswordChanged,
                        onTogglePasswordVisibility = unifiedAuthViewModel::togglePasswordVisibility,
                        onRememberUserIdChanged = unifiedAuthViewModel::onRememberUserIdChanged,
                        onLoginClicked = unifiedAuthViewModel::submitLogin,
                        onForgotPasswordClicked = unifiedAuthViewModel::openResetDialog,
                        onGoogleSignInClicked = unifiedAuthViewModel::signInWithGoogle,
                        onDismissResetDialog = unifiedAuthViewModel::dismissResetDialog,
                        onResetUserIdChanged = unifiedAuthViewModel::onResetUserIdChanged,
                        onResetOtpChanged = unifiedAuthViewModel::onResetOtpChanged,
                        onResetNewPasswordChanged = unifiedAuthViewModel::onResetNewPasswordChanged,
                        onResetConfirmPasswordChanged = unifiedAuthViewModel::onResetConfirmPasswordChanged,
                        onSubmitForgotPassword = unifiedAuthViewModel::submitForgotPasswordRequest,
                        onAdvanceToCodeStep = unifiedAuthViewModel::advanceToResetCodeStep,
                        onSubmitResetConfirm = unifiedAuthViewModel::submitResetPasswordConfirm,
                        selectedLanguage = selectedLanguage,
                        onLanguageSelected = viewModel::selectLanguage,
                    )
                }
                            is UnifiedAuthGateState.PasswordChangeRequired -> {
                                ForcePasswordChangeScreen(
                                    session = gate.session,
                                    uiState = unifiedUiState,
                                    onCurrentPasswordChanged = unifiedAuthViewModel::onCurrentPasswordInput,
                                    onNewPasswordChanged = unifiedAuthViewModel::onNewPasswordInput,
                                    onConfirmPasswordChanged = unifiedAuthViewModel::onConfirmPasswordInput,
                                    onSubmit = unifiedAuthViewModel::submitChangePassword,
                                    onSignOut = { unifiedAuthViewModel.logout(context) },
                                )
                            }
                            is UnifiedAuthGateState.SubscriptionBlocked -> {
                                SubscriptionExpiredScreen(
                                    blocked = gate.blocked,
                                    onRetryCheck = unifiedAuthViewModel::revalidateOrRefreshActiveSession,
                                    onSignOutClicked = { unifiedAuthViewModel.logout(context) },
                                )
                            }
                            is UnifiedAuthGateState.Unauthorized -> {
                                UnauthorizedAccessScreen(
                                    maskedIdentifier = gate.maskedIdentifier,
                                    reason = gate.reason,
                                    onSignOutClicked = { unifiedAuthViewModel.logout(context) },
                                )
                            }
                            is UnifiedAuthGateState.Authorized -> {
                                when (gate.session.role) {
                                    UserRole.HOSPITAL_ADMIN -> key(gate.session.uid) {
                                        val hrViewModel: HrManagementViewModel = viewModel(
                                            key = "hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = HrManagementViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val orgViewModel: OrgManagementViewModel = viewModel(
                                            key = "org_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OrgManagementViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val empViewModel: EmployeeManagementViewModel = viewModel(
                                            key = "emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = EmployeeManagementViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val docViewModel: DocumentIdCardViewModel = viewModel(
                                            key = "doc_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = DocumentIdCardViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val jpViewModel: JoiningProbationViewModel = viewModel(
                                            key = "jp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = JoiningProbationViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val shiftViewModel: ShiftManagementViewModel = viewModel(
                                            key = "shift_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = ShiftManagementViewModel.provideFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                shiftRepository = container.shiftManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val saViewModel: ShiftAssignmentViewModel = viewModel(
                                            key = "sa_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = ShiftAssignmentViewModel.provideManagerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                assignmentRepository = container.shiftAssignmentRepository,
                                                shiftRepository = container.shiftManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val calViewModel: CalendarOffViewModel = viewModel(
                                            key = "cal_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = CalendarOffViewModel.provideManagerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                calendarRepository = container.calendarOffRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val drViewModel: DutyRosterViewModel = viewModel(
                                            key = "dr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = DutyRosterViewModel.provideManagerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                rosterRepository = container.dutyRosterRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                                calendarOffRepository = container.calendarOffRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val stfViewModel: StaffingViewModel = viewModel(
                                            key = "stf_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = StaffingViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                staffingRepository = container.staffingReplacementRepository,
                                                dutyRosterRepository = container.dutyRosterRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                                calendarOffRepository = container.calendarOffRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val attViewModel: AttendanceViewModel = viewModel(
                                            key = "att_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = AttendanceViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                attendanceRepository = container.attendanceRepository,
                                                locationProvider = container.attendanceLocationProvider,
                                                networkMonitor = container.networkMonitor,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                            ),
                                        )
                                        val acrViewModel: AttendanceCorrectionViewModel = viewModel(
                                            key = "acr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = AttendanceCorrectionViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                correctionRepository = container.attendanceCorrectionRepository,
                                                attendanceRepository = container.attendanceRepository,
                                                organizationRepository = container.organizationRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                            ),
                                        )
                                        val leaveViewModel: LeaveManagementViewModel = viewModel(
                                            key = "lv_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = LeaveManagementViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                leaveRepository = container.leaveManagementRepository,
                                                calendarRepository = container.calendarOffRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                staffingRepository = container.staffingReplacementRepository,
                                                organizationRepository = container.organizationRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                            ),
                                        )
                                        val hrScreen by hrViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val orgScreen by orgViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val empScreen by empViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val docScreen by docViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val jpScreen by jpViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val shiftState by shiftViewModel.state.collectAsStateWithLifecycle()
                                        val saState by saViewModel.state.collectAsStateWithLifecycle()
                                        val calState by calViewModel.state.collectAsStateWithLifecycle()
                                        val drState by drViewModel.state.collectAsStateWithLifecycle()
                                        val stfState by stfViewModel.state.collectAsStateWithLifecycle()
                                        val attState by attViewModel.state.collectAsStateWithLifecycle()
                                        val acrState by acrViewModel.state.collectAsStateWithLifecycle()
                                        val leaveState by leaveViewModel.state.collectAsStateWithLifecycle()
                                        val otViewModel: OvertimeManagementViewModel = viewModel(
                                            key = "ot_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OvertimeManagementViewModel.managerFactory(container, gate.session),
                                        )
                                        val otState by otViewModel.state.collectAsStateWithLifecycle()
                                        val odViewModel: OutdoorDutyViewModel = viewModel(
                                            key = "od_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OutdoorDutyViewModelFactory(
                                                repository = container.outdoorDutyManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                orgRepository = container.organizationRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                calendarRepository = container.calendarOffRepository,
                                                staffingRepository = container.staffingReplacementRepository,
                                                attendanceRepository = container.attendanceRepository,
                                                leaveRepository = container.leaveManagementRepository,
                                                locationProvider = container.attendanceLocationProvider,
                                            ),
                                        )
                                        val odState by odViewModel.state.collectAsStateWithLifecycle()
                                        val payrollViewModel: PayrollViewModel = viewModel(
                                            key = "pay_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = PayrollViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                userId = gate.session.uid,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                isEmployeeMode = false,
                                                payrollRepo = container.payrollManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                employeeRepo = container.employeeManagementRepository,
                                                attendanceRepo = container.attendanceRepository,
                                                correctionRepo = container.attendanceCorrectionRepository,
                                                leaveRepo = container.leaveManagementRepository,
                                                overtimeRepo = container.overtimeManagementRepository,
                                                outdoorDutyRepo = container.outdoorDutyManagementRepository,
                                                calendarRepo = container.calendarOffRepository,
                                            ),
                                        )
                                        val payrollState by payrollViewModel.state.collectAsStateWithLifecycle()
                                        val salarySlipViewModel: SalarySlipViewModel = viewModel(
                                            key = "slip_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = SalarySlipViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                currentUserId = gate.session.uid,
                                                callerAccess = SalarySlipCallerAccess(
                                                    uid = gate.session.uid,
                                                    label = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                    isAdmin = true,
                                                ),
                                                isEmployeeMode = false,
                                                slipRepo = container.salarySlipRepository,
                                                payrollRepo = container.payrollManagementRepository,
                                                hospitalRepo = container.hospitalManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                empRepo = container.employeeManagementRepository,
                                            ),
                                        )
                                        val salarySlipState by salarySlipViewModel.state.collectAsStateWithLifecycle()
                                        var showAdminLoans by remember(gate.session.uid) { mutableStateOf(false) }
                                        val loanViewModel: LoanViewModel = viewModel(
                                            key = "loan_adm_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = LoanViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                currentUserId = gate.session.uid,
                                                callerAccess = LoanCallerAccess(
                                                    uid = gate.session.uid,
                                                    label = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                    isAdmin = true,
                                                    canManagePolicies = true,
                                                    canManageRequests = true,
                                                    canApprove = true,
                                                    canDisburse = true,
                                                    canRecordRepayments = true,
                                                    canViewReports = true,
                                                ),
                                                isEmployeeMode = false,
                                                loanRepo = container.loanManagementRepository,
                                                empRepo = container.employeeManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                payrollRepo = container.payrollManagementRepository,
                                            ),
                                        )
                                        val loanState by loanViewModel.state.collectAsStateWithLifecycle()
                                        var showAdminExit by remember(gate.session.uid) { mutableStateOf(false) }
                                        var showAdminEss by remember(gate.session.uid) { mutableStateOf(false) }
                                        var showAdminNotifications by remember(gate.session.uid) { mutableStateOf(false) }
                                        var showAdminReports by remember(gate.session.uid) { mutableStateOf(false) }
                                        val empStatusMsg by empViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val docStatusMsg by docViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val jpStatusMsg by jpViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val orgMetricsState by orgViewModel.metricsState.collectAsStateWithLifecycle()
                                        val hrStats by hrViewModel.dashboardStats.collectAsStateWithLifecycle()
                                        val hrAccountsState by hrViewModel.hrAccounts.collectAsStateWithLifecycle()
                                        val filteredHrs by hrViewModel.filteredHrAccounts.collectAsStateWithLifecycle()
                                        val hrSearch by hrViewModel.searchQuery.collectAsStateWithLifecycle()
                                        val hrFilter by hrViewModel.selectedFilter.collectAsStateWithLifecycle()
                                        val hrPageLimit by hrViewModel.pageLimit.collectAsStateWithLifecycle()
                                        val selectedHr by hrViewModel.selectedHr.collectAsStateWithLifecycle()
                                        val selectedHrLogs by hrViewModel.selectedHrLogs.collectAsStateWithLifecycle()
                                        val createHrForm by hrViewModel.createForm.collectAsStateWithLifecycle()
                                        val editHrForm by hrViewModel.editForm.collectAsStateWithLifecycle()
                                        val permsDraft by hrViewModel.permissionsDraft.collectAsStateWithLifecycle()
                                        val hrHandoff by hrViewModel.credentialHandoff.collectAsStateWithLifecycle()
                                        val hrStatusMsg by hrViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val hrBusy by hrViewModel.isBusy.collectAsStateWithLifecycle()
                                        val orgStatusMsg by orgViewModel.statusMessage.collectAsStateWithLifecycle()

                                        LaunchedEffect(hrStatusMsg) {
                                            val msg = hrStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                hrViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(orgStatusMsg) {
                                            val msg = orgStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                orgViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(empStatusMsg) {
                                            val msg = empStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                empViewModel.clearStatusMessage()
                                                hrViewModel.refreshDashboard()
                                            }
                                        }
                                        LaunchedEffect(docStatusMsg) {
                                            val msg = docStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                docViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(jpStatusMsg) {
                                            val msg = jpStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                jpViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(shiftViewModel) {
                                            shiftViewModel.events.collect { ev ->
                                                val msg = when (ev) {
                                                    is ShiftUiEvent.Message -> ev.text
                                                    is ShiftUiEvent.Error -> ev.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(saViewModel) {
                                            saViewModel.events.collect { ev ->
                                                val msg = when (ev) {
                                                    is ShiftAssignmentUiEvent.Message -> ev.text
                                                    is ShiftAssignmentUiEvent.Error -> ev.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(calViewModel) {
                                            calViewModel.events.collect { ev ->
                                                val msg = when (ev) {
                                                    is CalendarUiEvent.Message -> ev.text
                                                    is CalendarUiEvent.Error -> ev.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        hrHandoff?.let { handoff ->
                                            HrOneTimeCredentialDialog(
                                                handoff = handoff,
                                                onDismiss = hrViewModel::dismissCredentialHandoff,
                                            )
                                        }

                                        LaunchedEffect(drViewModel) {
                                            drViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is DutyRosterUiEvent.Message -> event.text
                                                    is DutyRosterUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(stfViewModel) {
                                            stfViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is StaffingUiEvent.Message -> event.text
                                                    is StaffingUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(attViewModel) {
                                            attViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is AttendanceUiEvent.Message -> event.text
                                                    is AttendanceUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(acrViewModel) {
                                            acrViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is CorrectionUiEvent.Message -> event.text
                                                    is CorrectionUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(leaveViewModel) {
                                            leaveViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is LeaveUiEvent.Message -> event.text
                                                    is LeaveUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(otViewModel) {
                                            otViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
                                        }

                                        LaunchedEffect(payrollState.message, payrollState.error) {
                                            val msg = payrollState.error ?: payrollState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                payrollViewModel.clearMessages()
                                            }
                                        }

                                        LaunchedEffect(salarySlipState.message, salarySlipState.error) {
                                            val msg = salarySlipState.error ?: salarySlipState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                salarySlipViewModel.clearMessages()
                                            }
                                        }

                                        LaunchedEffect(loanState.message, loanState.error) {
                                            val msg = loanState.error ?: loanState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                loanViewModel.clearMessages()
                                            }
                                        }

                                        if (showAdminExit) {
                                            ExitWorkspaceHost(
                                                container = container,
                                                uid = gate.session.uid,
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                hospitalName = gate.session.hospitalName.orEmpty(),
                                                role = UserRole.HOSPITAL_ADMIN,
                                                employeeMode = false,
                                                onBack = { showAdminExit = false },
                                            )
                                        } else if (showAdminNotifications) {
                                            AdminAnnouncementsHost(
                                                container = container,
                                                session = gate.session,
                                                role = UserRole.HOSPITAL_ADMIN,
                                                hrPermissions = com.example.models.HrPermissions(),
                                                hrAccountActive = true,
                                                onBack = { showAdminNotifications = false },
                                                onOpenEssAdmin = {
                                                    showAdminNotifications = false
                                                    showAdminEss = true
                                                },
                                            )
                                        } else if (showAdminReports) {
                                            ReportsHost(
                                                container = container,
                                                session = gate.session,
                                                hrAccountActive = true,
                                                snackbarHostState = snackbarHostState,
                                                onOpenSalarySlips = {
                                                    showAdminReports = false
                                                    salarySlipViewModel.openAdminWorkspace()
                                                },
                                                onBack = { showAdminReports = false },
                                            )
                                        } else if (showAdminEss) {
                                            AdminEssWorkspaceHost(
                                                container = container,
                                                session = gate.session,
                                                hrAccountActive = true,
                                                snackbarHostState = snackbarHostState,
                                                onBack = { showAdminEss = false },
                                            )
                                        } else if (showAdminLoans) {
                                            AdminLoanScreen(
                                                state = loanState,
                                                onSelectTab = loanViewModel::selectAdminTab,
                                                onUpdateTypeFilter = loanViewModel::updateTypeFilter,
                                                onUpdatePolicyForm = loanViewModel::updatePolicyForm,
                                                onSavePolicy = loanViewModel::savePolicy,
                                                onTogglePolicy = loanViewModel::togglePolicyActive,
                                                onHrVerify = loanViewModel::hrVerify,
                                                onApprove = loanViewModel::approve,
                                                onReject = loanViewModel::reject,
                                                onOpenLoanDetail = loanViewModel::openLoanDetail,
                                                onCloseLoanDetail = loanViewModel::closeLoanDetail,
                                                onRecordDisbursement = loanViewModel::recordDisbursement,
                                                onRecordRepayment = loanViewModel::recordManualRepayment,
                                                onPostPayrollRecoveries = loanViewModel::postPayrollRecoveries,
                                                onBackClicked = { showAdminLoans = false },
                                            )
                                        } else if (salarySlipState.screen != SalarySlipScreen.None) {
                                            SalarySlipWorkspaceHost(
                                                viewModel = salarySlipViewModel,
                                                onBackClicked = salarySlipViewModel::closeWorkspace,
                                            )
                                        } else if (payrollState.screen != PayrollScreen.None) {
                                            PayrollWorkspaceHost(
                                                viewModel = payrollViewModel,
                                                onBackClicked = payrollViewModel::closeWorkspace,
                                            )
                                        } else if (odState.screen != OutdoorDutyScreen.None) {
                                            OutdoorDutyWorkspaceHost(
                                                viewModel = odViewModel,
                                                onBackClicked = odViewModel::close,
                                            )
                                        } else if (otState.screen !is OvertimeScreen.None) {
                                            OvertimeWorkspaceHost(
                                                viewModel = otViewModel,
                                                isAdmin = true,
                                                onBackClicked = otViewModel::closeWorkspace,
                                            )
                                        } else if (leaveState.screen !is LeaveScreen.None) {
                                            LeaveWorkspaceHost(
                                                viewModel = leaveViewModel,
                                                isAdmin = true,
                                            )
                                        } else if (acrState.screen !is CorrectionScreen.None) {
                                            AttendanceCorrectionWorkspaceHost(
                                                viewModel = acrViewModel,
                                                isAdmin = true,
                                                canManageAttendance = true,
                                            )
                                        } else if (attState.screen !is AttendanceScreen.None) {
                                            AttendanceWorkspaceHost(
                                                viewModel = attViewModel,
                                                isAdmin = true,
                                                canManageAttendance = true,
                                                canManageOutdoorDuty = true,
                                            )
                                        } else if (stfState.screen !is StaffingScreen.None) {
                                            StaffingWorkspaceHost(
                                                viewModel = stfViewModel,
                                                canManageShortage = true,
                                                canManageReplacements = true,
                                                isAdmin = true,
                                            )
                                        } else if (drState.screen !is DutyRosterScreen.None) {
                                            DutyRosterWorkspaceHost(
                                                viewModel = drViewModel,
                                                canManage = true,
                                                openShortageDates = stfState.openShortageDates,
                                            )
                                        } else if (calState.screen !is CalendarScreen.None) {
                                            CalendarWorkspaceHost(
                                                viewModel = calViewModel,
                                                canManage = true,
                                            )
                                        } else if (saState.screen !is ShiftAssignmentScreen.None) {
                                            ShiftAssignmentWorkspaceHost(
                                                viewModel = saViewModel,
                                                canManage = true,
                                                conflictCount = calState.shiftConflicts.size,
                                                onReviewConflicts = {
                                                    calViewModel.selectTab(CalendarViewTab.CONFLICTS)
                                                    calViewModel.openWorkspace()
                                                },
                                            )
                                        } else if (shiftState.screen !is ShiftWorkspaceScreen.None) {
                                            ShiftWorkspaceHost(
                                                viewModel = shiftViewModel,
                                                canManage = true,
                                            )
                                        } else if (jpScreen !is JoiningProbationScreen.None) {
                                            JoiningProbationWorkspaceHost(
                                                jpViewModel = jpViewModel,
                                                jpScreen = jpScreen,
                                                canManage = true,
                                            )
                                        } else if (docScreen !is DocumentWorkspaceScreen.None) {
                                            DocumentWorkspaceHost(
                                                docViewModel = docViewModel,
                                                docScreen = docScreen,
                                                callerRole = UserRole.HOSPITAL_ADMIN,
                                                canManage = true,
                                            )
                                        } else if (empScreen !is EmployeeWorkspaceScreen.None) {
                                            EmployeeWorkspaceHost(
                                                empViewModel = empViewModel,
                                                empScreen = empScreen,
                                                canManage = true,
                                                canViewDocuments = true,
                                                onOpenDocuments = docViewModel::openEmployeeDocuments,
                                                onOpenIdCard = docViewModel::openDigitalIdCard,
                                                canManageJoiningProbation = true,
                                                onOpenJoiningProbation = jpViewModel::openForEmployee,
                                            )
                                        } else if (orgScreen !is OrgWorkspaceScreen.None) {
                                            OrgWorkspaceHost(
                                                orgViewModel = orgViewModel,
                                                orgScreen = orgScreen,
                                                canManageDepartments = true,
                                                canManageDesignations = true,
                                            )
                                        } else when (val ws = hrScreen) {
                                            is HrWorkspaceScreen.Dashboard -> com.example.presentation.admindash.AdminDashboardHost(
                                                container = container,
                                                session = gate.session,
                                                role = UserRole.HOSPITAL_ADMIN,
                                                hrPermissions = com.example.models.HrPermissions(),
                                                onQuickAction = { key ->
                                                    when (key) {
                                                        com.example.models.AdminQuickActionKey.EMPLOYEES -> empViewModel.openEmployeeList()
                                                        com.example.models.AdminQuickActionKey.ATTENDANCE -> attViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.LEAVE -> leaveViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.SHIFTS -> shiftViewModel.openDashboard()
                                                        com.example.models.AdminQuickActionKey.OVERTIME -> otViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.OUTDOOR_DUTY -> odViewModel.openAdminWorkspace(
                                                            gate.session.hospitalId.orEmpty(),
                                                            gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                        )
                                                        com.example.models.AdminQuickActionKey.PAYROLL -> payrollViewModel.openAdminWorkspace()
                                                        com.example.models.AdminQuickActionKey.LOANS -> showAdminLoans = true
                                                        com.example.models.AdminQuickActionKey.EXIT -> showAdminExit = true
                                                        com.example.models.AdminQuickActionKey.REPORTS -> showAdminReports = true
                                                        com.example.models.AdminQuickActionKey.SALARY_SLIPS -> salarySlipViewModel.openAdminWorkspace()
                                                        com.example.models.AdminQuickActionKey.NOTIFICATIONS -> showAdminNotifications = true
                                                        com.example.models.AdminQuickActionKey.ESS_ADMIN -> showAdminEss = true
                                                        com.example.models.AdminQuickActionKey.HR_ACCOUNTS -> hrViewModel.openHrList()
                                                        com.example.models.AdminQuickActionKey.DEPARTMENTS -> orgViewModel.openDepartmentList()
                                                        com.example.models.AdminQuickActionKey.DESIGNATIONS -> orgViewModel.openDesignationList()
                                                        com.example.models.AdminQuickActionKey.DOCUMENTS -> docViewModel.openDashboard()
                                                        com.example.models.AdminQuickActionKey.JOINING_PROBATION -> jpViewModel.openDashboard()
                                                        com.example.models.AdminQuickActionKey.SHIFT_ASSIGNMENTS -> saViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.CALENDAR -> calViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.DUTY_ROSTER -> drViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.STAFFING -> stfViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.CORRECTIONS -> acrViewModel.openWorkspace()
                                                    }
                                                },
                                                onChangePassword = unifiedAuthViewModel::openChangePasswordDialog,
                                                onRevalidateSession = unifiedAuthViewModel::revalidateOrRefreshActiveSession,
                                                onSignOut = { unifiedAuthViewModel.logout(context) },
                                            )
                                            is HrWorkspaceScreen.HrList -> HrManagementScreen(
                                                hrAccountsState = hrAccountsState,
                                                filteredAccounts = filteredHrs,
                                                searchQuery = hrSearch,
                                                selectedFilter = hrFilter,
                                                pageLimit = hrPageLimit,
                                                onSearchChanged = hrViewModel::onSearchQueryChanged,
                                                onFilterSelected = hrViewModel::onFilterSelected,
                                                onCreateHrClicked = hrViewModel::openCreateHr,
                                                onHrClicked = { hr -> hrViewModel.openHrProfile(hr.id) },
                                                onLoadMoreClicked = hrViewModel::loadMoreHrAccounts,
                                                onRetryClicked = hrViewModel::observeHrList,
                                                onBackClicked = hrViewModel::navigateBack,
                                            )
                                            is HrWorkspaceScreen.CreateHr -> CreateHrScreen(
                                                formState = createHrForm,
                                                isBackendConfigured = hrViewModel.isBackendConfigured,
                                                onUpdateForm = hrViewModel::updateCreateForm,
                                                onRegenerateUserId = hrViewModel::regenerateHrUserId,
                                                onTogglePermission = hrViewModel::toggleCreatePermission,
                                                onSubmit = hrViewModel::submitCreateHr,
                                                onBackClicked = hrViewModel::navigateBack,
                                            )
                                            is HrWorkspaceScreen.HrProfile -> HrProfileScreen(
                                                hr = selectedHr,
                                                isBusy = hrBusy,
                                                onEditClicked = hrViewModel::openEditHr,
                                                onPermissionsClicked = hrViewModel::openPermissionsEditor,
                                                onActivityHistoryClicked = hrViewModel::openActivityHistory,
                                                onToggleActiveRequested = hrViewModel::setHrActive,
                                                onResetPasswordRequested = hrViewModel::requestPasswordReset,
                                                onBackClicked = hrViewModel::navigateBack,
                                            )
                                            is HrWorkspaceScreen.EditHr -> EditHrScreen(
                                                formState = editHrForm,
                                                onUpdateForm = hrViewModel::updateEditForm,
                                                onSubmit = hrViewModel::submitEditHr,
                                                onBackClicked = hrViewModel::navigateBack,
                                            )
                                            is HrWorkspaceScreen.HrPermissionsEditor -> HrPermissionsScreen(
                                                hrName = selectedHr?.fullName.orEmpty(),
                                                hrUserId = selectedHr?.hrUserId.orEmpty(),
                                                permissions = permsDraft,
                                                isBusy = hrBusy,
                                                onTogglePermission = hrViewModel::toggleDraftPermission,
                                                onSaveClicked = { hrViewModel.savePermissions(ws.hrId) },
                                                onBackClicked = hrViewModel::navigateBack,
                                            )
                                            is HrWorkspaceScreen.HrActivityHistory -> HrActivityHistoryScreen(
                                                hrName = selectedHr?.fullName.orEmpty(),
                                                logsState = selectedHrLogs,
                                                onBackClicked = hrViewModel::navigateBack,
                                            )
                                        }
                                    }
                                    UserRole.HR_MANAGER -> key(gate.session.uid) {
                                        HrManagerNavBranch(container, gate, unifiedAuthViewModel, snackbarHostState, context)
                                    }
                                    UserRole.EMPLOYEE -> key(gate.session.uid) {
                                        EmployeeNavBranch(container, gate, unifiedAuthViewModel, snackbarHostState, context)
                                    }
                                    UserRole.SUPER_ADMIN -> key(gate.session.uid) {
                                        val saSession = remember(gate.session) { gate.session.toSuperAdminSessionInfo() }
                                        val dashboardViewModel: SuperAdminDashboardViewModel = viewModel(
                                            key = gate.session.uid,
                                            factory = SuperAdminDashboardViewModel.provideFactory(
                                                container = container,
                                                actorLabel = gate.session.displayLabel,
                                            ),
                                        )
                                        val hospitalViewModel: HospitalManagementViewModel = viewModel(
                                            key = "hospitals_${gate.session.uid}",
                                            factory = HospitalManagementViewModel.provideFactory(
                                                container = container,
                                                actorLabel = gate.session.displayLabel,
                                            ),
                                        )
                                        val subscriptionViewModel: SubscriptionViewModel = viewModel(
                                            key = "subscriptions_${gate.session.uid}",
                                            factory = SubscriptionViewModel.provideFactory(
                                                container = container,
                                                actorLabel = gate.session.displayLabel,
                                            ),
                                        )
                                    val metricsState by dashboardViewModel.metricsState.collectAsStateWithLifecycle()
                                    val lockInfo by dashboardViewModel.lockInfo.collectAsStateWithLifecycle()
                                    val activitiesState by dashboardViewModel.recentActivities.collectAsStateWithLifecycle()
                                    val alertsState by dashboardViewModel.securityAlerts.collectAsStateWithLifecycle()
                                    val actionMessage by dashboardViewModel.actionMessage.collectAsStateWithLifecycle()

                                    val workspaceScreen by hospitalViewModel.currentScreen.collectAsStateWithLifecycle()
                                    val hospitalsState by hospitalViewModel.hospitalsState.collectAsStateWithLifecycle()
                                    val filteredHospitals by hospitalViewModel.filteredHospitals.collectAsStateWithLifecycle()
                                    val searchQuery by hospitalViewModel.searchQuery.collectAsStateWithLifecycle()
                                    val selectedFilter by hospitalViewModel.selectedFilter.collectAsStateWithLifecycle()
                                    val formState by hospitalViewModel.formState.collectAsStateWithLifecycle()
                                    val selectedHospital by hospitalViewModel.selectedHospital.collectAsStateWithLifecycle()
                                    val hospitalLogs by hospitalViewModel.selectedHospitalLogs.collectAsStateWithLifecycle()
                                    val adminFormState by hospitalViewModel.adminFormState.collectAsStateWithLifecycle()
                                    val credentialHandoff by hospitalViewModel.credentialHandoff.collectAsStateWithLifecycle()
                                    val hospitalStatusMsg by hospitalViewModel.statusMessage.collectAsStateWithLifecycle()
                                    val isActionInProgress by hospitalViewModel.isActionInProgress.collectAsStateWithLifecycle()

                                    val plansState by subscriptionViewModel.plansState.collectAsStateWithLifecycle()
                                    val subConfig by subscriptionViewModel.configState.collectAsStateWithLifecycle()
                                    val planFormState by subscriptionViewModel.planFormState.collectAsStateWithLifecycle()
                                    val assignFormState by subscriptionViewModel.assignFormState.collectAsStateWithLifecycle()
                                    val subOverviewState by subscriptionViewModel.overviewState.collectAsStateWithLifecycle()
                                    val filteredSubOverviews by subscriptionViewModel.filteredOverviews.collectAsStateWithLifecycle()
                                    val subOverviewFilter by subscriptionViewModel.overviewFilter.collectAsStateWithLifecycle()
                                    val hospSubsState by subscriptionViewModel.hospitalSubscriptionsState.collectAsStateWithLifecycle()
                                    val hospSubHistoryState by subscriptionViewModel.hospitalHistoryState.collectAsStateWithLifecycle()
                                    val selectedSubId by subscriptionViewModel.selectedSubscriptionId.collectAsStateWithLifecycle()
                                    val subStatusMsg by subscriptionViewModel.statusMessage.collectAsStateWithLifecycle()
                                    val isSubBusy by subscriptionViewModel.isBusy.collectAsStateWithLifecycle()

                                    LaunchedEffect(actionMessage) {
                                        val msg = actionMessage
                                        if (!msg.isNullOrBlank()) {
                                            snackbarHostState.showSnackbar(msg)
                                            dashboardViewModel.clearActionMessage()
                                        }
                                    }

                                    LaunchedEffect(hospitalStatusMsg) {
                                        val msg = hospitalStatusMsg
                                        if (!msg.isNullOrBlank()) {
                                            snackbarHostState.showSnackbar(msg)
                                            hospitalViewModel.clearStatusMessage()
                                            dashboardViewModel.refreshDashboard()
                                        }
                                    }

                                    LaunchedEffect(subStatusMsg) {
                                        val msg = subStatusMsg
                                        if (!msg.isNullOrBlank()) {
                                            snackbarHostState.showSnackbar(msg)
                                            subscriptionViewModel.clearStatusMessage()
                                            dashboardViewModel.refreshDashboard()
                                        }
                                    }

                                    if (adminFormState.isOpen) {
                                        CreateHospitalAdminDialog(
                                            state = adminFormState,
                                            onUpdateForm = hospitalViewModel::updateAdminForm,
                                            onRegenerateCredentials = hospitalViewModel::regenerateAdminCredentials,
                                            onSubmit = hospitalViewModel::submitCreateHospitalAdmin,
                                            onDismiss = hospitalViewModel::dismissCreateAdminDialog,
                                        )
                                    }

                                    credentialHandoff?.let { handoff ->
                                        OneTimeCredentialHandoffDialog(
                                            handoff = handoff,
                                            onDismiss = hospitalViewModel::dismissCredentialHandoff,
                                        )
                                    }

                                    when (workspaceScreen) {
                                        is AdminWorkspaceScreen.Dashboard -> {
                                            SuperAdminDashboardScreen(
                                                session = saSession,
                                                metricsState = metricsState,
                                                lockInfo = lockInfo,
                                                activitiesState = activitiesState,
                                                alertsState = alertsState,
                                                onRefreshClicked = dashboardViewModel::refreshDashboard,
                                                onRevalidateClicked = unifiedAuthViewModel::revalidateOrRefreshActiveSession,
                                                onAcknowledgeAlert = dashboardViewModel::acknowledgeAlert,
                                                onLogoutClicked = { unifiedAuthViewModel.logout(context) },
                                                onOpenHospitalList = { filter -> hospitalViewModel.openHospitalList(filter) },
                                                onOpenRegisterHospital = hospitalViewModel::openCreateHospital,
                                                onOpenSubscriptionPlans = hospitalViewModel::openSubscriptionPlans,
                                                onOpenSubscriptionOverview = { filter ->
                                                    subscriptionViewModel.refreshOverviews(filter)
                                                    hospitalViewModel.openSubscriptionOverview(filter)
                                                },
                                                onOpenAuthSecurityPolicy = unifiedAuthViewModel::openSecurityPolicyDialog,
                                            )
                                        }
                                        is AdminWorkspaceScreen.HospitalList -> {
                                            HospitalManagementScreen(
                                                hospitalsState = hospitalsState,
                                                filteredHospitals = filteredHospitals,
                                                searchQuery = searchQuery,
                                                selectedFilter = selectedFilter,
                                                onSearchChanged = hospitalViewModel::onSearchQueryChanged,
                                                onFilterSelected = hospitalViewModel::onFilterSelected,
                                                onRegisterClicked = hospitalViewModel::openCreateHospital,
                                                onHospitalClicked = { h -> hospitalViewModel.openHospitalDetail(h.id) },
                                                onEditClicked = hospitalViewModel::openEditHospital,
                                                onStatusChangeRequested = hospitalViewModel::changeHospitalStatus,
                                                onBackClicked = {
                                                    hospitalViewModel.openDashboard()
                                                    dashboardViewModel.refreshDashboard()
                                                },
                                            )
                                        }
                                        is AdminWorkspaceScreen.HospitalForm -> {
                                            HospitalRegistrationScreen(
                                                formState = formState,
                                                onUpdateForm = hospitalViewModel::updateForm,
                                                onRegenerateId = hospitalViewModel::regenerateHospitalId,
                                                onSubmit = { hospitalViewModel.submitHospitalForm() },
                                                onBackClicked = hospitalViewModel::navigateBack,
                                            )
                                        }
                                        is AdminWorkspaceScreen.HospitalDetail -> {
                                            val detailId = (workspaceScreen as AdminWorkspaceScreen.HospitalDetail).hospitalId
                                            val jpAggregateStats by remember(detailId) {
                                                container.joiningProbationRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val shiftAggregateStats by remember(detailId) {
                                                container.shiftManagementRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val shiftAssignmentStats by remember(detailId) {
                                                container.shiftAssignmentRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val calendarStats by remember(detailId) {
                                                container.calendarOffRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val dutyRosterStats by remember(detailId) {
                                                container.dutyRosterRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val staffingStats by remember(detailId) {
                                                container.staffingReplacementRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val attendanceStats by remember(detailId) {
                                                container.attendanceRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val attendanceCorrectionStats by remember(detailId) {
                                                container.attendanceCorrectionRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val leaveStats by remember(detailId) {
                                                container.leaveManagementRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val overtimeStats by remember(detailId) {
                                                container.overtimeManagementRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val outdoorDutyStats by remember(detailId) {
                                                container.outdoorDutyManagementRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            val payrollStats by remember(detailId) {
                                                container.payrollManagementRepository.observeAggregateStats(detailId)
                                            }.collectAsStateWithLifecycle(initialValue = null)
                                            HospitalDetailScreen(
                                                hospital = selectedHospital,
                                                auditLogsState = hospitalLogs,
                                                isActionInProgress = isActionInProgress,
                                                onEditClicked = hospitalViewModel::openEditHospital,
                                                onStatusChanged = { st -> hospitalViewModel.changeHospitalStatus(detailId, st) },
                                                onCreateAdminClicked = { hospitalViewModel.openCreateAdminDialog(detailId) },
                                                onToggleAdminActive = { active -> hospitalViewModel.toggleHospitalAdminActive(detailId, active) },
                                                onResetAdminClicked = { hospitalViewModel.requestAdminReset(detailId) },
                                                onAssignSubscriptionClicked = {
                                                    selectedHospital?.let { h ->
                                                        subscriptionViewModel.prepareAssignForm(h)
                                                        hospitalViewModel.openAssignSubscription(h.id)
                                                    }
                                                },
                                                onViewSubscriptionClicked = {
                                                    val subId = selectedHospital?.activeSubscriptionId
                                                    subscriptionViewModel.focusHospital(detailId, subId)
                                                    hospitalViewModel.openSubscriptionDetail(detailId, subId)
                                                },
                                                onViewSubscriptionHistoryClicked = {
                                                    subscriptionViewModel.focusHospital(detailId, selectedHospital?.activeSubscriptionId)
                                                    hospitalViewModel.openSubscriptionHistory(detailId)
                                                },
                                                joiningProbationStats = jpAggregateStats,
                                                shiftAggregateStats = shiftAggregateStats,
                                                shiftAssignmentStats = shiftAssignmentStats,
                                                calendarStats = calendarStats,
                                                dutyRosterStats = dutyRosterStats,
                                                staffingStats = staffingStats,
                                                attendanceStats = attendanceStats,
                                                attendanceCorrectionStats = attendanceCorrectionStats,
                                                leaveStats = leaveStats,
                                                overtimeStats = overtimeStats,
                                                outdoorDutyStats = outdoorDutyStats,
                                                payrollStats = payrollStats,
                                                onBackClicked = hospitalViewModel::navigateBack,
                                            )
                                        }
                                        is AdminWorkspaceScreen.SubscriptionPlans -> {
                                            SubscriptionPlansScreen(
                                                plansState = plansState,
                                                config = subConfig,
                                                planFormState = planFormState,
                                                isBusy = isSubBusy,
                                                onCreatePlanClicked = subscriptionViewModel::openCreatePlan,
                                                onEditPlanClicked = subscriptionViewModel::openEditPlan,
                                                onTogglePlanActive = subscriptionViewModel::togglePlanActive,
                                                onUpdatePlanForm = subscriptionViewModel::updatePlanForm,
                                                onSubmitPlanForm = subscriptionViewModel::submitPlanForm,
                                                onDismissPlanForm = subscriptionViewModel::dismissPlanForm,
                                                onSaveWarningConfig = subscriptionViewModel::saveWarningConfig,
                                                onBackClicked = {
                                                    hospitalViewModel.openDashboard()
                                                    dashboardViewModel.refreshDashboard()
                                                },
                                            )
                                        }
                                        is AdminWorkspaceScreen.SubscriptionOverview -> {
                                            ExpiringSubscriptionsScreen(
                                                overviewState = subOverviewState,
                                                filteredItems = filteredSubOverviews,
                                                selectedFilter = subOverviewFilter,
                                                isBusy = isSubBusy,
                                                isSchedulerConfigured = subscriptionViewModel.isBackgroundSchedulerConfigured,
                                                onFilterSelected = subscriptionViewModel::setOverviewFilter,
                                                onRefreshExpirySweep = subscriptionViewModel::runManualExpirySweep,
                                                onOpenPlans = hospitalViewModel::openSubscriptionPlans,
                                                onItemClicked = { item ->
                                                    subscriptionViewModel.focusHospital(item.hospitalId, item.subscription.id)
                                                    hospitalViewModel.openSubscriptionDetail(item.hospitalId, item.subscription.id)
                                                },
                                                onSendNoticeClicked = { item ->
                                                    subscriptionViewModel.sendExpiryNotice(
                                                        item.hospitalId,
                                                        item.hospitalName,
                                                        item.daysRemaining,
                                                    )
                                                },
                                                onBackClicked = {
                                                    hospitalViewModel.openDashboard()
                                                    dashboardViewModel.refreshDashboard()
                                                },
                                            )
                                        }
                                        is AdminWorkspaceScreen.AssignSubscription -> {
                                            val hId = (workspaceScreen as AdminWorkspaceScreen.AssignSubscription).hospitalId
                                            AssignSubscriptionScreen(
                                                formState = assignFormState,
                                                plansState = plansState,
                                                onSelectPlan = subscriptionViewModel::selectPlanForAssignment,
                                                onUpdateForm = subscriptionViewModel::updateAssignForm,
                                                onOpenCreatePlans = hospitalViewModel::openSubscriptionPlans,
                                                onSubmit = { available ->
                                                    subscriptionViewModel.submitAssignSubscription(available) {
                                                        hospitalViewModel.openSubscriptionDetail(hId, null)
                                                    }
                                                },
                                                onBackClicked = hospitalViewModel::navigateBack,
                                            )
                                        }
                                        is AdminWorkspaceScreen.SubscriptionDetail -> {
                                            val detailScreen = workspaceScreen as AdminWorkspaceScreen.SubscriptionDetail
                                            val subsList = (hospSubsState as? com.example.core.UiState.Success)?.data.orEmpty()
                                            val activeSub = subsList.firstOrNull {
                                                it.id == (selectedSubId ?: detailScreen.subscriptionId ?: selectedHospital?.activeSubscriptionId)
                                            } ?: subsList.firstOrNull()
                                            selectedHospital?.let { h ->
                                                SubscriptionDetailScreen(
                                                    hospital = h,
                                                    subscription = activeSub,
                                                    isBusy = isSubBusy,
                                                    onAssignNewClicked = {
                                                        subscriptionViewModel.prepareAssignForm(h)
                                                        hospitalViewModel.openAssignSubscription(h.id)
                                                    },
                                                    onOpenHistoryClicked = {
                                                        subscriptionViewModel.focusHospital(h.id, activeSub?.id)
                                                        hospitalViewModel.openSubscriptionHistory(h.id)
                                                    },
                                                    onChangeStatus = { newStatus, cancelIso, note ->
                                                        activeSub?.let { sub ->
                                                            subscriptionViewModel.changeSubscriptionStatus(
                                                                h.id, sub.id, newStatus, cancelIso, note,
                                                            )
                                                        }
                                                    },
                                                    onRenewOrExtend = { newExpiryIso, isRenewal, note ->
                                                        activeSub?.let { sub ->
                                                            subscriptionViewModel.renewOrExtendSubscription(
                                                                h.id, sub.id, newExpiryIso, isRenewal, note,
                                                            )
                                                        }
                                                    },
                                                    onBackClicked = hospitalViewModel::navigateBack,
                                                )
                                            }
                                        }
                                        is AdminWorkspaceScreen.SubscriptionHistory -> {
                                            val hId = (workspaceScreen as AdminWorkspaceScreen.SubscriptionHistory).hospitalId
                                            SubscriptionHistoryScreen(
                                                hospitalName = selectedHospital?.name ?: hId,
                                                subscriptionsState = hospSubsState,
                                                historyState = hospSubHistoryState,
                                                onSubscriptionClicked = { subId ->
                                                    subscriptionViewModel.selectSubscription(subId)
                                                    hospitalViewModel.openSubscriptionDetail(hId, subId)
                                                },
                                                onBackClicked = hospitalViewModel::navigateBack,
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

@Composable
fun StartupSessionCheckingScreen(modifier: Modifier = Modifier) {
    Surface(
        color = NavyPrimary,
        modifier = modifier
            .fillMaxSize()
            .testTag("auth_gate_checking"),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MedicalTeal.copy(alpha = 0.22f),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.LocalHospital,
                        contentDescription = stringResource(R.string.app_name),
                        tint = PureWhite,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = PureWhite,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(20.dp))
            CircularProgressIndicator(color = MedicalTeal)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.auth_checking_session),
                style = MaterialTheme.typography.bodyMedium,
                color = PureWhite.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun OrgWorkspaceHost(
    orgViewModel: OrgManagementViewModel,
    orgScreen: OrgWorkspaceScreen,
    canManageDepartments: Boolean,
    canManageDesignations: Boolean,
) {
    val deptsState by orgViewModel.departmentsState.collectAsStateWithLifecycle()
    val filteredDepts by orgViewModel.filteredDepartments.collectAsStateWithLifecycle()
    val deptSearch by orgViewModel.deptSearchQuery.collectAsStateWithLifecycle()
    val deptFilter by orgViewModel.deptFilter.collectAsStateWithLifecycle()
    val deptLimit by orgViewModel.deptPageLimit.collectAsStateWithLifecycle()

    val desigsState by orgViewModel.designationsState.collectAsStateWithLifecycle()
    val filteredDesigs by orgViewModel.filteredDesignations.collectAsStateWithLifecycle()
    val desigSearch by orgViewModel.desigSearchQuery.collectAsStateWithLifecycle()
    val desigFilter by orgViewModel.desigFilter.collectAsStateWithLifecycle()
    val desigDeptFilter by orgViewModel.desigDepartmentFilter.collectAsStateWithLifecycle()
    val desigLimit by orgViewModel.desigPageLimit.collectAsStateWithLifecycle()

    val metricsState by orgViewModel.metricsState.collectAsStateWithLifecycle()
    val selectedDept by orgViewModel.selectedDepartment.collectAsStateWithLifecycle()
    val selectedDesig by orgViewModel.selectedDesignation.collectAsStateWithLifecycle()
    val detailLogs by orgViewModel.detailLogsState.collectAsStateWithLifecycle()
    val deptForm by orgViewModel.deptForm.collectAsStateWithLifecycle()
    val desigForm by orgViewModel.desigForm.collectAsStateWithLifecycle()
    val isBusy by orgViewModel.isBusy.collectAsStateWithLifecycle()

    val metrics = (metricsState as? com.example.core.UiState.Success)?.data
    val deptCountMap = remember(metrics) {
        metrics?.departmentEmployeeCounts?.associateBy { it.departmentId }.orEmpty()
    }
    val desigEmpCounts = metrics?.designationEmployeeCounts.orEmpty()
    val allDepts = (deptsState as? com.example.core.UiState.Success)?.data.orEmpty()
    val allDesigs = (desigsState as? com.example.core.UiState.Success)?.data.orEmpty()

    when (orgScreen) {
        OrgWorkspaceScreen.None -> Unit
        OrgWorkspaceScreen.DepartmentList -> DepartmentListScreen(
            departmentsState = deptsState,
            filteredDepartments = filteredDepts,
            departmentCounts = deptCountMap,
            searchQuery = deptSearch,
            selectedFilter = deptFilter,
            pageLimit = deptLimit,
            canManage = canManageDepartments,
            onSearchChanged = orgViewModel::onDeptSearchChanged,
            onFilterSelected = orgViewModel::onDeptFilterSelected,
            onCreateClicked = orgViewModel::openCreateDepartment,
            onDepartmentClicked = { d -> orgViewModel.openDepartmentDetail(d.id) },
            onLoadMoreClicked = orgViewModel::loadMoreDepartments,
            onRetryClicked = orgViewModel::observeDepartmentsList,
            onBackClicked = orgViewModel::navigateBack,
        )
        is OrgWorkspaceScreen.DepartmentForm -> DepartmentFormScreen(
            formState = deptForm,
            onUpdateForm = orgViewModel::updateDepartmentForm,
            onSubmit = orgViewModel::submitDepartmentForm,
            onBackClicked = orgViewModel::navigateBack,
        )
        is OrgWorkspaceScreen.DepartmentDetail -> DepartmentDetailScreen(
            department = selectedDept,
            designations = allDesigs,
            employeeCount = deptCountMap[orgScreen.departmentId]?.employeeCount ?: 0,
            logsState = detailLogs,
            canManageDepartment = canManageDepartments,
            canManageDesignation = canManageDesignations,
            isBusy = isBusy,
            onEditClicked = orgViewModel::openEditDepartment,
            onToggleActiveRequested = orgViewModel::toggleDepartmentActive,
            onViewDesignationsClicked = { dId -> orgViewModel.openDesignationList(departmentId = dId) },
            onCreateDesignationClicked = { dId -> orgViewModel.openCreateDesignation(presetDepartmentId = dId) },
            onBackClicked = orgViewModel::navigateBack,
        )
        OrgWorkspaceScreen.DesignationList -> DesignationListScreen(
            designationsState = desigsState,
            filteredDesignations = filteredDesigs,
            departments = allDepts,
            employeeCounts = desigEmpCounts,
            searchQuery = desigSearch,
            selectedFilter = desigFilter,
            selectedDepartmentFilter = desigDeptFilter,
            pageLimit = desigLimit,
            canManage = canManageDesignations,
            onSearchChanged = orgViewModel::onDesigSearchChanged,
            onFilterSelected = orgViewModel::onDesigFilterSelected,
            onDepartmentFilterSelected = orgViewModel::onDesigDepartmentFilterSelected,
            onCreateClicked = { orgViewModel.openCreateDesignation(presetDepartmentId = desigDeptFilter) },
            onDesignationClicked = { d -> orgViewModel.openDesignationDetail(d.id) },
            onLoadMoreClicked = orgViewModel::loadMoreDesignations,
            onRetryClicked = orgViewModel::observeDesignationsList,
            onBackClicked = orgViewModel::navigateBack,
        )
        is OrgWorkspaceScreen.DesignationForm -> DesignationFormScreen(
            formState = desigForm,
            departments = allDepts,
            onUpdateForm = orgViewModel::updateDesignationForm,
            onSubmit = orgViewModel::submitDesignationForm,
            onBackClicked = orgViewModel::navigateBack,
        )
        is OrgWorkspaceScreen.DesignationDetail -> DesignationDetailScreen(
            designation = selectedDesig,
            departmentName = selectedDesig?.let { sd -> allDepts.firstOrNull { it.id == sd.departmentId }?.name }.orEmpty(),
            employeeCount = selectedDesig?.let { desigEmpCounts[it.id] } ?: 0,
            logsState = detailLogs,
            canManage = canManageDesignations,
            isBusy = isBusy,
            onEditClicked = orgViewModel::openEditDesignation,
            onToggleActiveRequested = orgViewModel::toggleDesignationActive,
            onBackClicked = orgViewModel::navigateBack,
        )
    }
}

@Composable
private fun EmployeeWorkspaceHost(
    empViewModel: EmployeeManagementViewModel,
    empScreen: EmployeeWorkspaceScreen,
    canManage: Boolean,
    canViewDocuments: Boolean = false,
    onOpenDocuments: (com.example.models.Employee) -> Unit = {},
    onOpenIdCard: (com.example.models.Employee) -> Unit = {},
    canManageJoiningProbation: Boolean = false,
    onOpenJoiningProbation: (com.example.models.Employee) -> Unit = {},
) {
    val empsState by empViewModel.employeesState.collectAsStateWithLifecycle()
    val filteredEmps by empViewModel.filteredEmployees.collectAsStateWithLifecycle()
    val departments by empViewModel.departments.collectAsStateWithLifecycle()
    val designations by empViewModel.designations.collectAsStateWithLifecycle()
    val search by empViewModel.searchQuery.collectAsStateWithLifecycle()
    val statusFilter by empViewModel.statusFilter.collectAsStateWithLifecycle()
    val deptFilter by empViewModel.departmentFilter.collectAsStateWithLifecycle()
    val pageLimit by empViewModel.pageLimit.collectAsStateWithLifecycle()
    val selectedEmp by empViewModel.selectedEmployee.collectAsStateWithLifecycle()
    val empLogs by empViewModel.selectedEmployeeLogs.collectAsStateWithLifecycle()
    val formState by empViewModel.formState.collectAsStateWithLifecycle()
    val isBusy by empViewModel.isBusy.collectAsStateWithLifecycle()

    when (empScreen) {
        EmployeeWorkspaceScreen.None -> Unit
        EmployeeWorkspaceScreen.EmployeeList -> EmployeeListScreen(
            employeesState = empsState,
            filteredEmployees = filteredEmps,
            departments = departments,
            designations = designations,
            searchQuery = search,
            selectedFilter = statusFilter,
            selectedDepartmentId = deptFilter,
            pageLimit = pageLimit,
            canManage = canManage,
            onSearchChanged = empViewModel::onSearchChanged,
            onFilterSelected = empViewModel::onStatusFilterSelected,
            onDepartmentFilterSelected = empViewModel::onDepartmentFilterSelected,
            onCreateClicked = empViewModel::openCreateEmployee,
            onEmployeeClicked = { emp -> empViewModel.openEmployeeDetail(emp.id) },
            onLoadMoreClicked = empViewModel::loadMoreEmployees,
            onRetryClicked = empViewModel::observeEmployeesList,
            onBackClicked = empViewModel::navigateBack,
        )
        is EmployeeWorkspaceScreen.EmployeeForm -> EmployeeFormScreen(
            formState = formState,
            departments = departments,
            designations = designations,
            onUpdateForm = empViewModel::updateForm,
            onRegenerateEmployeeCode = empViewModel::regenerateEmployeeCode,
            onSubmit = empViewModel::submitForm,
            onRehireCandidate = { candidate, input -> empViewModel.rehireEmployee(candidate.id, input) },
            onBackClicked = empViewModel::navigateBack,
        )
        is EmployeeWorkspaceScreen.EmployeeDetail -> EmployeeDetailScreen(
            employee = selectedEmp,
            departments = departments,
            designations = designations,
            logsState = empLogs,
            canManage = canManage,
            isBusy = isBusy,
            onEditClicked = empViewModel::openEditEmployee,
            onToggleActiveRequested = empViewModel::setEmployeeActive,
            onRehireRequested = empViewModel::rehireEmployee,
            onBackClicked = empViewModel::navigateBack,
            canViewDocuments = canViewDocuments,
            onOpenDocuments = onOpenDocuments,
            onOpenIdCard = onOpenIdCard,
            canManageJoiningProbation = canManageJoiningProbation,
            onOpenJoiningProbation = onOpenJoiningProbation,
        )
    }
}




@Composable
private fun HrManagerNavBranch(
    container: AppContainer,
    gate: UnifiedAuthGateState.Authorized,
    unifiedAuthViewModel: UnifiedAuthViewModel,
    snackbarHostState: SnackbarHostState,
    context: android.content.Context,
) {
                                        val orgViewModel: OrgManagementViewModel = viewModel(
                                            key = "org_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OrgManagementViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val empViewModel: EmployeeManagementViewModel = viewModel(
                                            key = "emp_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = EmployeeManagementViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val docViewModel: DocumentIdCardViewModel = viewModel(
                                            key = "doc_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = DocumentIdCardViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val jpViewModel: JoiningProbationViewModel = viewModel(
                                            key = "jp_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = JoiningProbationViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val shiftViewModel: ShiftManagementViewModel = viewModel(
                                            key = "shift_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = ShiftManagementViewModel.provideFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                shiftRepository = container.shiftManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val saViewModel: ShiftAssignmentViewModel = viewModel(
                                            key = "sa_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = ShiftAssignmentViewModel.provideManagerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                assignmentRepository = container.shiftAssignmentRepository,
                                                shiftRepository = container.shiftManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val calViewModel: CalendarOffViewModel = viewModel(
                                            key = "cal_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = CalendarOffViewModel.provideManagerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                calendarRepository = container.calendarOffRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val drViewModel: DutyRosterViewModel = viewModel(
                                            key = "dr_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = DutyRosterViewModel.provideManagerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                rosterRepository = container.dutyRosterRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                                calendarOffRepository = container.calendarOffRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val stfViewModel: StaffingViewModel = viewModel(
                                            key = "stf_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = StaffingViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                staffingRepository = container.staffingReplacementRepository,
                                                dutyRosterRepository = container.dutyRosterRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                                calendarOffRepository = container.calendarOffRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                            ),
                                        )
                                        val attViewModel: AttendanceViewModel = viewModel(
                                            key = "att_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = AttendanceViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                attendanceRepository = container.attendanceRepository,
                                                locationProvider = container.attendanceLocationProvider,
                                                networkMonitor = container.networkMonitor,
                                                employeeRepository = container.employeeManagementRepository,
                                                organizationRepository = container.organizationRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                            ),
                                        )
                                        val acrViewModel: AttendanceCorrectionViewModel = viewModel(
                                            key = "acr_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = AttendanceCorrectionViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                correctionRepository = container.attendanceCorrectionRepository,
                                                attendanceRepository = container.attendanceRepository,
                                                organizationRepository = container.organizationRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                            ),
                                        )
                                        val leaveViewModel: LeaveManagementViewModel = viewModel(
                                            key = "lv_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = LeaveManagementViewModel.managerFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                leaveRepository = container.leaveManagementRepository,
                                                calendarRepository = container.calendarOffRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                staffingRepository = container.staffingReplacementRepository,
                                                organizationRepository = container.organizationRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                            ),
                                        )
                                        val orgScreen by orgViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val empScreen by empViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val docScreen by docViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val jpScreen by jpViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val shiftState by shiftViewModel.state.collectAsStateWithLifecycle()
                                        val saState by saViewModel.state.collectAsStateWithLifecycle()
                                        val calState by calViewModel.state.collectAsStateWithLifecycle()
                                        val drState by drViewModel.state.collectAsStateWithLifecycle()
                                        val stfState by stfViewModel.state.collectAsStateWithLifecycle()
                                        val attState by attViewModel.state.collectAsStateWithLifecycle()
                                        val acrState by acrViewModel.state.collectAsStateWithLifecycle()
                                        val leaveState by leaveViewModel.state.collectAsStateWithLifecycle()
                                        val orgMetricsState by orgViewModel.metricsState.collectAsStateWithLifecycle()
                                        val callerPerms by orgViewModel.callerPermissions.collectAsStateWithLifecycle()
                                        val canManageEmps by empViewModel.canManageEmployees.collectAsStateWithLifecycle()
                                        val canManageDocs by docViewModel.canManageDocuments.collectAsStateWithLifecycle()
                                        val canManageJp by jpViewModel.canManage.collectAsStateWithLifecycle()
                                        val canManageShifts = callerPerms.shiftRosterMgmt && shiftState.canManage
                                        val canManageCalendar = callerPerms.holidayCalendarMgmt && calState.canManage
                                        val canManageShortage = callerPerms.staffShortageMgmt && stfState.access.canManageShortage
                                        val canManageReplacements = callerPerms.shiftReplacementMgmt && stfState.access.canManageReplacements
                                        val canManageStaffing = canManageShortage || canManageReplacements
                                        val canManageAtt = callerPerms.attendanceMgmt && attState.access.canManageAttendance
                                        val canManageOutdoor = callerPerms.outdoorDutyMgmt && attState.access.canManageOutdoorDuty
                                        val canOpenAttWorkspace = canManageAtt || canManageOutdoor
                                        val canManageLeave = callerPerms.leavePolicyMgmt ||
                                            callerPerms.leaveRequestMgmt ||
                                            callerPerms.leaveBalanceMgmt ||
                                            callerPerms.leaveAccrualMgmt ||
                                            callerPerms.leaveReportView
                                        val otViewModel: OvertimeManagementViewModel = viewModel(
                                            key = "ot_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OvertimeManagementViewModel.managerFactory(container, gate.session),
                                        )
                                        val otState by otViewModel.state.collectAsStateWithLifecycle()
                                        val odViewModel: OutdoorDutyViewModel = viewModel(
                                            key = "od_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OutdoorDutyViewModelFactory(
                                                repository = container.outdoorDutyManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                orgRepository = container.organizationRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                calendarRepository = container.calendarOffRepository,
                                                staffingRepository = container.staffingReplacementRepository,
                                                attendanceRepository = container.attendanceRepository,
                                                leaveRepository = container.leaveManagementRepository,
                                                locationProvider = container.attendanceLocationProvider,
                                            ),
                                        )
                                        val odState by odViewModel.state.collectAsStateWithLifecycle()
                                        val canManageOutdoorDutyPhase20 = callerPerms.outdoorDutyPolicyMgmt ||
                                            callerPerms.outdoorDutyRequestMgmt ||
                                            callerPerms.outdoorDutyApprovalMgmt ||
                                            callerPerms.outdoorDutyReportView ||
                                            callerPerms.outdoorDutyMgmt
                                        val canManageOvertime = callerPerms.overtimePolicyMgmt ||
                                            callerPerms.overtimeRequestMgmt ||
                                            callerPerms.overtimeApprovalMgmt ||
                                            callerPerms.overtimeAssignmentMgmt ||
                                            callerPerms.overtimeRateMgmt ||
                                            callerPerms.overtimeReportView
                                        val payrollViewModel: PayrollViewModel = viewModel(
                                            key = "pay_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = PayrollViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                userId = gate.session.uid,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                isEmployeeMode = false,
                                                payrollRepo = container.payrollManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                employeeRepo = container.employeeManagementRepository,
                                                attendanceRepo = container.attendanceRepository,
                                                correctionRepo = container.attendanceCorrectionRepository,
                                                leaveRepo = container.leaveManagementRepository,
                                                overtimeRepo = container.overtimeManagementRepository,
                                                outdoorDutyRepo = container.outdoorDutyManagementRepository,
                                                calendarRepo = container.calendarOffRepository,
                                            ),
                                        )
                                        val payrollState by payrollViewModel.state.collectAsStateWithLifecycle()
                                        val canManagePayroll = callerPerms.salaryComponentMgmt ||
                                            callerPerms.salaryStructureMgmt ||
                                            callerPerms.payrollGenerate ||
                                            callerPerms.payrollVerify ||
                                            callerPerms.payrollApprove ||
                                            callerPerms.payrollReportView ||
                                            callerPerms.salaryHoldMgmt ||
                                            callerPerms.payrollView ||
                                            callerPerms.payrollProcess
                                        val canManageSalarySlips = callerPerms.salarySlipGenerate ||
                                            callerPerms.salarySlipView ||
                                            callerPerms.payrollReportExport ||
                                            callerPerms.salaryPaymentHistoryView ||
                                            callerPerms.payrollReportView ||
                                            callerPerms.payrollApprove
                                        val salarySlipViewModel: SalarySlipViewModel = viewModel(
                                            key = "slip_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = SalarySlipViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                currentUserId = gate.session.uid,
                                                callerAccess = SalarySlipCallerAccess(
                                                    uid = gate.session.uid,
                                                    label = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                    isAdmin = false,
                                                    canGenerateSlips = callerPerms.salarySlipGenerate,
                                                    canViewSlips = callerPerms.salarySlipView || callerPerms.payrollView,
                                                    canViewReports = callerPerms.payrollReportView || callerPerms.reportsView,
                                                    canExportReports = callerPerms.payrollReportExport,
                                                    canViewPaymentHistory = callerPerms.salaryPaymentHistoryView || callerPerms.payrollView,
                                                    canUpdatePayments = callerPerms.payrollApprove,
                                                ),
                                                isEmployeeMode = false,
                                                slipRepo = container.salarySlipRepository,
                                                payrollRepo = container.payrollManagementRepository,
                                                hospitalRepo = container.hospitalManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                empRepo = container.employeeManagementRepository,
                                            ),
                                        )
                                        val salarySlipState by salarySlipViewModel.state.collectAsStateWithLifecycle()
                                        val canManageLoans = callerPerms.loanPolicyMgmt ||
                                            callerPerms.loanRequestMgmt ||
                                            callerPerms.loanApprovalMgmt ||
                                            callerPerms.loanDisbursementMgmt ||
                                            callerPerms.loanRepaymentMgmt ||
                                            callerPerms.loanReportView
                                        var showHrLoans by remember(gate.session.uid) { mutableStateOf(false) }
                                        val loanHrViewModel: LoanViewModel = viewModel(
                                            key = "loan_hr_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = LoanViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                currentUserId = gate.session.uid,
                                                callerAccess = LoanCallerAccess(
                                                    uid = gate.session.uid,
                                                    label = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                    isAdmin = false,
                                                    canManagePolicies = callerPerms.loanPolicyMgmt,
                                                    canManageRequests = callerPerms.loanRequestMgmt,
                                                    canApprove = callerPerms.loanApprovalMgmt,
                                                    canDisburse = callerPerms.loanDisbursementMgmt,
                                                    canRecordRepayments = callerPerms.loanRepaymentMgmt,
                                                    canViewReports = callerPerms.loanReportView,
                                                ),
                                                isEmployeeMode = false,
                                                loanRepo = container.loanManagementRepository,
                                                empRepo = container.employeeManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                payrollRepo = container.payrollManagementRepository,
                                            ),
                                        )
                                        val loanHrState by loanHrViewModel.state.collectAsStateWithLifecycle()
                                        val exitHrAccess = ExitCallerAccess(
                                            uid = gate.session.uid,
                                            role = UserRole.HR_MANAGER,
                                            hospitalId = gate.session.hospitalId.orEmpty(),
                                            hrPermissions = callerPerms,
                                            hrAccountActive = true,
                                        )
                                        val canManageExit = exitHrAccess.canAccessAnyAdminExit
                                        var showHrExit by remember(gate.session.uid) { mutableStateOf(false) }
                                        val canManageEss = callerPerms.employeeDashboardConfig ||
                                            callerPerms.employeeProfileRequestMgmt ||
                                            callerPerms.employeeSupportMgmt ||
                                            callerPerms.employeeAnnouncementMgmt
                                        val canManageNotifications = callerPerms.employeeAnnouncementMgmt || callerPerms.announcementsMgmt
                                        var showHrEss by remember(gate.session.uid) { mutableStateOf(false) }
                                        var showHrNotifications by remember(gate.session.uid) { mutableStateOf(false) }
                                        val canAccessAnyReport = remember(gate.session.uid, callerPerms) {
                                            ReportCallerAccess(
                                                uid = gate.session.uid,
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                role = UserRole.HR_MANAGER,
                                                hrPermissions = callerPerms,
                                                hrAccountActive = true,
                                            ).accessibleReports().isNotEmpty()
                                        }
                                        var showHrReports by remember(gate.session.uid) { mutableStateOf(false) }
                                        val orgStatusMsg by orgViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val empStatusMsg by empViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val docStatusMsg by docViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val jpStatusMsg by jpViewModel.statusMessage.collectAsStateWithLifecycle()

                                        LaunchedEffect(orgStatusMsg) {
                                            val msg = orgStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                orgViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(empStatusMsg) {
                                            val msg = empStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                empViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(docStatusMsg) {
                                            val msg = docStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                docViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(jpStatusMsg) {
                                            val msg = jpStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                jpViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(shiftViewModel) {
                                            shiftViewModel.events.collect { ev ->
                                                val msg = when (ev) {
                                                    is ShiftUiEvent.Message -> ev.text
                                                    is ShiftUiEvent.Error -> ev.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(saViewModel) {
                                            saViewModel.events.collect { ev ->
                                                val msg = when (ev) {
                                                    is ShiftAssignmentUiEvent.Message -> ev.text
                                                    is ShiftAssignmentUiEvent.Error -> ev.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(calViewModel) {
                                            calViewModel.events.collect { ev ->
                                                val msg = when (ev) {
                                                    is CalendarUiEvent.Message -> ev.text
                                                    is CalendarUiEvent.Error -> ev.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(drViewModel) {
                                            drViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is DutyRosterUiEvent.Message -> event.text
                                                    is DutyRosterUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(stfViewModel) {
                                            stfViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is StaffingUiEvent.Message -> event.text
                                                    is StaffingUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(attViewModel) {
                                            attViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is AttendanceUiEvent.Message -> event.text
                                                    is AttendanceUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(acrViewModel) {
                                            acrViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is CorrectionUiEvent.Message -> event.text
                                                    is CorrectionUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(leaveViewModel) {
                                            leaveViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is LeaveUiEvent.Message -> event.text
                                                    is LeaveUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(otViewModel) {
                                            otViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
                                        }

                                        LaunchedEffect(payrollState.message, payrollState.error) {
                                            val msg = payrollState.error ?: payrollState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                payrollViewModel.clearMessages()
                                            }
                                        }

                                        LaunchedEffect(salarySlipState.message, salarySlipState.error) {
                                            val msg = salarySlipState.error ?: salarySlipState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                salarySlipViewModel.clearMessages()
                                            }
                                        }

                                        LaunchedEffect(loanHrState.message, loanHrState.error) {
                                            val msg = loanHrState.error ?: loanHrState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                loanHrViewModel.clearMessages()
                                            }
                                        }

                                        if (showHrExit && canManageExit) {
                                            ExitWorkspaceHost(
                                                container = container,
                                                uid = gate.session.uid,
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                hospitalName = gate.session.hospitalName.orEmpty(),
                                                role = UserRole.HR_MANAGER,
                                                hrPermissions = callerPerms,
                                                employeeMode = false,
                                                onBack = { showHrExit = false },
                                            )
                                        } else if (showHrNotifications && canManageNotifications) {
                                            AdminAnnouncementsHost(
                                                container = container,
                                                session = gate.session,
                                                role = UserRole.HR_MANAGER,
                                                hrPermissions = callerPerms,
                                                hrAccountActive = true,
                                                onBack = { showHrNotifications = false },
                                                onOpenEssAdmin = if (canManageEss) {
                                                    {
                                                        showHrNotifications = false
                                                        showHrEss = true
                                                    }
                                                } else null,
                                            )
                                        } else if (showHrReports && canAccessAnyReport) {
                                            ReportsHost(
                                                container = container,
                                                session = gate.session,
                                                hrPermissions = callerPerms,
                                                hrAccountActive = true,
                                                snackbarHostState = snackbarHostState,
                                                onOpenSalarySlips = if (canManageSalarySlips) {
                                                    {
                                                        showHrReports = false
                                                        salarySlipViewModel.openAdminWorkspace()
                                                    }
                                                } else null,
                                                onBack = { showHrReports = false },
                                            )
                                        } else if (showHrEss && canManageEss) {
                                            AdminEssWorkspaceHost(
                                                container = container,
                                                session = gate.session,
                                                hrPermissions = callerPerms,
                                                hrAccountActive = true,
                                                snackbarHostState = snackbarHostState,
                                                onBack = { showHrEss = false },
                                            )
                                        } else if (showHrLoans && canManageLoans) {
                                            AdminLoanScreen(
                                                state = loanHrState,
                                                onSelectTab = loanHrViewModel::selectAdminTab,
                                                onUpdateTypeFilter = loanHrViewModel::updateTypeFilter,
                                                onUpdatePolicyForm = loanHrViewModel::updatePolicyForm,
                                                onSavePolicy = loanHrViewModel::savePolicy,
                                                onTogglePolicy = loanHrViewModel::togglePolicyActive,
                                                onHrVerify = loanHrViewModel::hrVerify,
                                                onApprove = loanHrViewModel::approve,
                                                onReject = loanHrViewModel::reject,
                                                onOpenLoanDetail = loanHrViewModel::openLoanDetail,
                                                onCloseLoanDetail = loanHrViewModel::closeLoanDetail,
                                                onRecordDisbursement = loanHrViewModel::recordDisbursement,
                                                onRecordRepayment = loanHrViewModel::recordManualRepayment,
                                                onPostPayrollRecoveries = loanHrViewModel::postPayrollRecoveries,
                                                onBackClicked = { showHrLoans = false },
                                            )
                                        } else if (salarySlipState.screen != SalarySlipScreen.None && canManageSalarySlips) {
                                            SalarySlipWorkspaceHost(
                                                viewModel = salarySlipViewModel,
                                                onBackClicked = salarySlipViewModel::closeWorkspace,
                                            )
                                        } else if (payrollState.screen != PayrollScreen.None && canManagePayroll) {
                                            PayrollWorkspaceHost(
                                                viewModel = payrollViewModel,
                                                onBackClicked = payrollViewModel::closeWorkspace,
                                            )
                                        } else if (odState.screen != OutdoorDutyScreen.None && canManageOutdoorDutyPhase20) {
                                            OutdoorDutyWorkspaceHost(
                                                viewModel = odViewModel,
                                                onBackClicked = odViewModel::close,
                                            )
                                        } else if (otState.screen !is OvertimeScreen.None && canManageOvertime) {
                                            OvertimeWorkspaceHost(
                                                viewModel = otViewModel,
                                                isAdmin = false,
                                                onBackClicked = otViewModel::closeWorkspace,
                                            )
                                        } else if (leaveState.screen !is LeaveScreen.None && canManageLeave) {
                                            LeaveWorkspaceHost(
                                                viewModel = leaveViewModel,
                                                isAdmin = false,
                                            )
                                        } else if (acrState.screen !is CorrectionScreen.None && canManageAtt) {
                                            AttendanceCorrectionWorkspaceHost(
                                                viewModel = acrViewModel,
                                                isAdmin = false,
                                                canManageAttendance = canManageAtt,
                                            )
                                        } else if (attState.screen !is AttendanceScreen.None && canOpenAttWorkspace) {
                                            AttendanceWorkspaceHost(
                                                viewModel = attViewModel,
                                                isAdmin = false,
                                                canManageAttendance = canManageAtt,
                                                canManageOutdoorDuty = canManageOutdoor,
                                            )
                                        } else if (stfState.screen !is StaffingScreen.None && canManageStaffing) {
                                            StaffingWorkspaceHost(
                                                viewModel = stfViewModel,
                                                canManageShortage = canManageShortage,
                                                canManageReplacements = canManageReplacements,
                                                isAdmin = false,
                                            )
                                        } else if (drState.screen !is DutyRosterScreen.None && canManageShifts) {
                                            DutyRosterWorkspaceHost(
                                                viewModel = drViewModel,
                                                canManage = canManageShifts,
                                                openShortageDates = stfState.openShortageDates,
                                            )
                                        } else if (calState.screen !is CalendarScreen.None && canManageCalendar) {
                                            CalendarWorkspaceHost(
                                                viewModel = calViewModel,
                                                canManage = canManageCalendar,
                                            )
                                        } else if (saState.screen !is ShiftAssignmentScreen.None && canManageShifts) {
                                            ShiftAssignmentWorkspaceHost(
                                                viewModel = saViewModel,
                                                canManage = canManageShifts,
                                                conflictCount = calState.shiftConflicts.size,
                                                showReviewConflicts = canManageCalendar,
                                                onReviewConflicts = {
                                                    if (canManageCalendar) {
                                                        calViewModel.selectTab(CalendarViewTab.CONFLICTS)
                                                        calViewModel.openWorkspace()
                                                    }
                                                },
                                            )
                                        } else if (shiftState.screen !is ShiftWorkspaceScreen.None && canManageShifts) {
                                            ShiftWorkspaceHost(
                                                viewModel = shiftViewModel,
                                                canManage = canManageShifts,
                                            )
                                        } else if (jpScreen !is JoiningProbationScreen.None && canManageJp) {
                                            JoiningProbationWorkspaceHost(
                                                jpViewModel = jpViewModel,
                                                jpScreen = jpScreen,
                                                canManage = canManageJp,
                                            )
                                        } else if (docScreen !is DocumentWorkspaceScreen.None && canManageDocs) {
                                            DocumentWorkspaceHost(
                                                docViewModel = docViewModel,
                                                docScreen = docScreen,
                                                callerRole = UserRole.HR_MANAGER,
                                                canManage = canManageDocs,
                                            )
                                        } else if (empScreen !is EmployeeWorkspaceScreen.None && canManageEmps) {
                                            EmployeeWorkspaceHost(
                                                empViewModel = empViewModel,
                                                empScreen = empScreen,
                                                canManage = canManageEmps,
                                                canViewDocuments = canManageDocs,
                                                onOpenDocuments = docViewModel::openEmployeeDocuments,
                                                onOpenIdCard = docViewModel::openDigitalIdCard,
                                                canManageJoiningProbation = canManageJp,
                                                onOpenJoiningProbation = jpViewModel::openForEmployee,
                                            )
                                        } else if (orgScreen !is OrgWorkspaceScreen.None) {
                                            OrgWorkspaceHost(
                                                orgViewModel = orgViewModel,
                                                orgScreen = orgScreen,
                                                canManageDepartments = callerPerms.departmentMgmt,
                                                canManageDesignations = callerPerms.designationMgmt,
                                            )
                                        } else {
                                            com.example.presentation.admindash.AdminDashboardHost(
                                                container = container,
                                                session = gate.session,
                                                role = UserRole.HR_MANAGER,
                                                hrPermissions = callerPerms,
                                                onQuickAction = { key ->
                                                    when (key) {
                                                        com.example.models.AdminQuickActionKey.EMPLOYEES -> if (canManageEmps) empViewModel.openEmployeeList()
                                                        com.example.models.AdminQuickActionKey.ATTENDANCE -> if (canOpenAttWorkspace) attViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.LEAVE -> if (canManageLeave) leaveViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.SHIFTS -> if (canManageShifts) shiftViewModel.openDashboard()
                                                        com.example.models.AdminQuickActionKey.OVERTIME -> if (canManageOvertime) otViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.OUTDOOR_DUTY -> if (canManageOutdoorDutyPhase20) {
                                                            odViewModel.openAdminWorkspace(
                                                                gate.session.hospitalId.orEmpty(),
                                                                gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                            )
                                                        }
                                                        com.example.models.AdminQuickActionKey.PAYROLL -> if (canManagePayroll) payrollViewModel.openAdminWorkspace()
                                                        com.example.models.AdminQuickActionKey.LOANS -> if (canManageLoans) showHrLoans = true
                                                        com.example.models.AdminQuickActionKey.EXIT -> if (canManageExit) showHrExit = true
                                                        com.example.models.AdminQuickActionKey.REPORTS -> if (canAccessAnyReport) showHrReports = true
                                                        com.example.models.AdminQuickActionKey.SALARY_SLIPS -> if (canManageSalarySlips) salarySlipViewModel.openAdminWorkspace()
                                                        com.example.models.AdminQuickActionKey.NOTIFICATIONS -> if (canManageNotifications) showHrNotifications = true else if (canManageEss) showHrEss = true
                                                        com.example.models.AdminQuickActionKey.ESS_ADMIN -> if (canManageEss) showHrEss = true
                                                        com.example.models.AdminQuickActionKey.HR_ACCOUNTS -> Unit
                                                        com.example.models.AdminQuickActionKey.DEPARTMENTS -> if (callerPerms.departmentMgmt) orgViewModel.openDepartmentList()
                                                        com.example.models.AdminQuickActionKey.DESIGNATIONS -> if (callerPerms.designationMgmt) orgViewModel.openDesignationList()
                                                        com.example.models.AdminQuickActionKey.DOCUMENTS -> if (canManageDocs) docViewModel.openDashboard()
                                                        com.example.models.AdminQuickActionKey.JOINING_PROBATION -> if (canManageJp) jpViewModel.openDashboard()
                                                        com.example.models.AdminQuickActionKey.SHIFT_ASSIGNMENTS -> if (canManageShifts) saViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.CALENDAR -> if (canManageCalendar) calViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.DUTY_ROSTER -> if (canManageShifts) drViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.STAFFING -> if (canManageStaffing) stfViewModel.openWorkspace()
                                                        com.example.models.AdminQuickActionKey.CORRECTIONS -> if (canManageAtt) acrViewModel.openWorkspace()
                                                    }
                                                },
                                                onChangePassword = unifiedAuthViewModel::openChangePasswordDialog,
                                                onRevalidateSession = unifiedAuthViewModel::revalidateOrRefreshActiveSession,
                                                onSignOut = { unifiedAuthViewModel.logout(context) },
                                            )
                                        }
}

@Composable
private fun EmployeeNavBranch(
    container: AppContainer,
    gate: UnifiedAuthGateState.Authorized,
    unifiedAuthViewModel: UnifiedAuthViewModel,
    snackbarHostState: SnackbarHostState,
    context: android.content.Context,
) {
                                        val docViewModel: DocumentIdCardViewModel = viewModel(
                                            key = "doc_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = DocumentIdCardViewModel.provideFactory(
                                                container = container,
                                                session = gate.session,
                                            ),
                                        )
                                        val saEmpViewModel: ShiftAssignmentViewModel = viewModel(
                                            key = "sa_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = ShiftAssignmentViewModel.provideEmployeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                selfEmployeeId = gate.session.employeeId,
                                                selfUserId = gate.session.uid,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                assignmentRepository = container.shiftAssignmentRepository,
                                            ),
                                        )
                                        val calEmpViewModel: CalendarOffViewModel = viewModel(
                                            key = "cal_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = CalendarOffViewModel.provideEmployeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                selfEmployeeId = gate.session.employeeId,
                                                selfUserId = gate.session.uid,
                                                selfDepartmentId = null,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                calendarRepository = container.calendarOffRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                            ),
                                        )
                                        val drEmpViewModel: DutyRosterViewModel = viewModel(
                                            key = "dr_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = DutyRosterViewModel.provideEmployeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                selfEmployeeId = gate.session.employeeId,
                                                selfUserId = gate.session.uid,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                rosterRepository = container.dutyRosterRepository,
                                                calendarOffRepository = container.calendarOffRepository,
                                            ),
                                        )
                                        val stfEmpViewModel: StaffingViewModel = viewModel(
                                            key = "stf_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = StaffingViewModel.employeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                selfEmployeeId = gate.session.employeeId,
                                                selfUserId = gate.session.uid,
                                                staffingRepository = container.staffingReplacementRepository,
                                            ),
                                        )
                                        val attEmpViewModel: AttendanceViewModel = viewModel(
                                            key = "att_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = AttendanceViewModel.employeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                selfEmployeeId = gate.session.employeeId,
                                                selfUserId = gate.session.uid,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                attendanceRepository = container.attendanceRepository,
                                                locationProvider = container.attendanceLocationProvider,
                                                networkMonitor = container.networkMonitor,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                            ),
                                        )
                                        val acrEmpViewModel: AttendanceCorrectionViewModel = viewModel(
                                            key = "acr_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = AttendanceCorrectionViewModel.employeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                selfEmployeeId = gate.session.employeeId,
                                                correctionRepository = container.attendanceCorrectionRepository,
                                                attendanceRepository = container.attendanceRepository,
                                                shiftManagementRepository = container.shiftManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                            ),
                                        )
                                        val leaveEmpViewModel: LeaveManagementViewModel = viewModel(
                                            key = "lv_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = LeaveManagementViewModel.employeeFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                selfUserId = gate.session.uid,
                                                selfEmployeeId = gate.session.employeeId,
                                                leaveRepository = container.leaveManagementRepository,
                                                calendarRepository = container.calendarOffRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                            ),
                                        )
                                        val docScreen by docViewModel.currentScreen.collectAsStateWithLifecycle()
                                        val docStatusMsg by docViewModel.statusMessage.collectAsStateWithLifecycle()
                                        val saEmpState by saEmpViewModel.state.collectAsStateWithLifecycle()
                                        val calEmpState by calEmpViewModel.state.collectAsStateWithLifecycle()
                                        val drEmpState by drEmpViewModel.state.collectAsStateWithLifecycle()
                                        val stfEmpState by stfEmpViewModel.state.collectAsStateWithLifecycle()
                                        val attEmpState by attEmpViewModel.state.collectAsStateWithLifecycle()
                                        val acrEmpState by acrEmpViewModel.state.collectAsStateWithLifecycle()
                                        val leaveEmpState by leaveEmpViewModel.state.collectAsStateWithLifecycle()
                                        val otEmpViewModel: OvertimeManagementViewModel = viewModel(
                                            key = "ot_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OvertimeManagementViewModel.employeeFactory(container, gate.session),
                                        )
                                        val otEmpState by otEmpViewModel.state.collectAsStateWithLifecycle()
                                        val odEmpViewModel: OutdoorDutyViewModel = viewModel(
                                            key = "od_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = OutdoorDutyViewModelFactory(
                                                repository = container.outdoorDutyManagementRepository,
                                                employeeRepository = container.employeeManagementRepository,
                                                orgRepository = container.organizationRepository,
                                                shiftAssignmentRepository = container.shiftAssignmentRepository,
                                                calendarRepository = container.calendarOffRepository,
                                                staffingRepository = container.staffingReplacementRepository,
                                                attendanceRepository = container.attendanceRepository,
                                                leaveRepository = container.leaveManagementRepository,
                                                locationProvider = container.attendanceLocationProvider,
                                            ),
                                        )
                                        val odEmpState by odEmpViewModel.state.collectAsStateWithLifecycle()
                                        val payrollEmpViewModel: PayrollViewModel = viewModel(
                                            key = "pay_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = PayrollViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                userId = gate.session.uid,
                                                actorLabel = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                isEmployeeMode = true,
                                                payrollRepo = container.payrollManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                employeeRepo = container.employeeManagementRepository,
                                                attendanceRepo = container.attendanceRepository,
                                                correctionRepo = container.attendanceCorrectionRepository,
                                                leaveRepo = container.leaveManagementRepository,
                                                overtimeRepo = container.overtimeManagementRepository,
                                                outdoorDutyRepo = container.outdoorDutyManagementRepository,
                                                calendarRepo = container.calendarOffRepository,
                                            ),
                                        )
                                        val payrollEmpState by payrollEmpViewModel.state.collectAsStateWithLifecycle()
                                        val salarySlipEmpViewModel: SalarySlipViewModel = viewModel(
                                            key = "slip_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = SalarySlipViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                currentUserId = gate.session.uid,
                                                callerAccess = SalarySlipCallerAccess(
                                                    uid = gate.session.uid,
                                                    label = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                    isAdmin = false,
                                                ),
                                                isEmployeeMode = true,
                                                slipRepo = container.salarySlipRepository,
                                                payrollRepo = container.payrollManagementRepository,
                                                hospitalRepo = container.hospitalManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                empRepo = container.employeeManagementRepository,
                                            ),
                                        )
                                        val salarySlipEmpState by salarySlipEmpViewModel.state.collectAsStateWithLifecycle()

                                        LaunchedEffect(docStatusMsg) {
                                            val msg = docStatusMsg
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                docViewModel.clearStatusMessage()
                                            }
                                        }
                                        LaunchedEffect(attEmpViewModel) {
                                            attEmpViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is AttendanceUiEvent.Message -> event.text
                                                    is AttendanceUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                        LaunchedEffect(acrEmpViewModel) {
                                            acrEmpViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is CorrectionUiEvent.Message -> event.text
                                                    is CorrectionUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(leaveEmpViewModel) {
                                            leaveEmpViewModel.events.collect { event ->
                                                val msg = when (event) {
                                                    is LeaveUiEvent.Message -> event.text
                                                    is LeaveUiEvent.Error -> event.text
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }

                                        LaunchedEffect(otEmpViewModel) {
                                            otEmpViewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
                                        }

                                        LaunchedEffect(salarySlipEmpState.message, salarySlipEmpState.error) {
                                            val msg = salarySlipEmpState.error ?: salarySlipEmpState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                salarySlipEmpViewModel.clearMessages()
                                            }
                                        }

                                        var showEmpLoans by remember(gate.session.uid) { mutableStateOf(false) }
                                        val loanEmpViewModel: LoanViewModel = viewModel(
                                            key = "loan_emp_${gate.session.uid}_${gate.session.hospitalId}",
                                            factory = LoanViewModelFactory(
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                currentUserId = gate.session.uid,
                                                callerAccess = LoanCallerAccess(
                                                    uid = gate.session.uid,
                                                    label = gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                ),
                                                isEmployeeMode = true,
                                                loanRepo = container.loanManagementRepository,
                                                empRepo = container.employeeManagementRepository,
                                                orgRepo = container.organizationRepository,
                                                payrollRepo = container.payrollManagementRepository,
                                            ),
                                        )
                                        val loanEmpState by loanEmpViewModel.state.collectAsStateWithLifecycle()
                                        var showEmpExit by remember(gate.session.uid) { mutableStateOf(false) }
                                        var showEmpReports by remember(gate.session.uid) { mutableStateOf(false) }
                                        LaunchedEffect(loanEmpState.message, loanEmpState.error) {
                                            val msg = loanEmpState.error ?: loanEmpState.message
                                            if (!msg.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(msg)
                                                loanEmpViewModel.clearMessages()
                                            }
                                        }

                                        if (showEmpExit) {
                                            ExitWorkspaceHost(
                                                container = container,
                                                uid = gate.session.uid,
                                                hospitalId = gate.session.hospitalId.orEmpty(),
                                                hospitalName = gate.session.hospitalName.orEmpty(),
                                                role = UserRole.EMPLOYEE,
                                                employeeMode = true,
                                                onBack = { showEmpExit = false },
                                            )
                                        } else if (showEmpReports) {
                                            ReportsHost(
                                                container = container,
                                                session = gate.session,
                                                snackbarHostState = snackbarHostState,
                                                onBack = { showEmpReports = false },
                                            )
                                        } else if (showEmpLoans) {
                                            EmployeeLoanScreen(
                                                state = loanEmpState,
                                                onSelectTab = loanEmpViewModel::selectEmployeeTab,
                                                onUpdateApplicationForm = loanEmpViewModel::updateApplicationForm,
                                                onSubmitApplication = loanEmpViewModel::submitEmployeeApplication,
                                                onWithdrawApplication = loanEmpViewModel::withdrawApplication,
                                                onOpenLoanDetail = loanEmpViewModel::openLoanDetail,
                                                onCloseLoanDetail = loanEmpViewModel::closeLoanDetail,
                                                onBackClicked = { showEmpLoans = false },
                                            )
                                        } else if (salarySlipEmpState.screen != SalarySlipScreen.None) {
                                            SalarySlipWorkspaceHost(
                                                viewModel = salarySlipEmpViewModel,
                                                onBackClicked = salarySlipEmpViewModel::closeWorkspace,
                                            )
                                        } else if (payrollEmpState.screen != PayrollScreen.None) {
                                            PayrollWorkspaceHost(
                                                viewModel = payrollEmpViewModel,
                                                onBackClicked = payrollEmpViewModel::closeWorkspace,
                                            )
                                        } else if (odEmpState.screen != OutdoorDutyScreen.None) {
                                            OutdoorDutyWorkspaceHost(
                                                viewModel = odEmpViewModel,
                                                onBackClicked = odEmpViewModel::close,
                                            )
                                        } else if (otEmpState.screen !is OvertimeScreen.None) {
                                            OvertimeWorkspaceHost(
                                                viewModel = otEmpViewModel,
                                                isAdmin = false,
                                                onBackClicked = otEmpViewModel::closeWorkspace,
                                            )
                                        } else if (leaveEmpState.screen !is LeaveScreen.None) {
                                            LeaveWorkspaceHost(
                                                viewModel = leaveEmpViewModel,
                                                isAdmin = false,
                                            )
                                        } else if (acrEmpState.screen !is CorrectionScreen.None) {
                                            AttendanceCorrectionWorkspaceHost(
                                                viewModel = acrEmpViewModel,
                                                isAdmin = false,
                                                canManageAttendance = false,
                                            )
                                        } else if (attEmpState.screen !is AttendanceScreen.None) {
                                            AttendanceWorkspaceHost(
                                                viewModel = attEmpViewModel,
                                                isAdmin = false,
                                                canManageAttendance = false,
                                                canManageOutdoorDuty = false,
                                            )
                                        } else if (stfEmpState.screen !is StaffingScreen.None) {
                                            StaffingWorkspaceHost(
                                                viewModel = stfEmpViewModel,
                                                canManageShortage = false,
                                                canManageReplacements = false,
                                                isAdmin = false,
                                                selfEmployeeId = gate.session.employeeId,
                                                selfUserId = gate.session.uid,
                                            )
                                        } else if (drEmpState.screen !is DutyRosterScreen.None) {
                                            DutyRosterWorkspaceHost(
                                                viewModel = drEmpViewModel,
                                                canManage = false,
                                            )
                                        } else if (calEmpState.screen !is CalendarScreen.None) {
                                            CalendarWorkspaceHost(
                                                viewModel = calEmpViewModel,
                                                canManage = false,
                                            )
                                        } else if (saEmpState.screen !is ShiftAssignmentScreen.None) {
                                            ShiftAssignmentWorkspaceHost(
                                                viewModel = saEmpViewModel,
                                                canManage = false,
                                            )
                                        } else if (docScreen !is DocumentWorkspaceScreen.None) {
                                            DocumentWorkspaceHost(
                                                docViewModel = docViewModel,
                                                docScreen = docScreen,
                                                callerRole = UserRole.EMPLOYEE,
                                                canManage = false,
                                            )
                                        } else {
                                            EmployeeEssWorkspaceHost(
                                                container = container,
                                                session = gate.session,
                                                snackbarHostState = snackbarHostState,
                                                onOpenModule = { modKey ->
                                                    when (modKey) {
                                                        EssModuleKey.ATTENDANCE -> attEmpViewModel.openWorkspace()
                                                        EssModuleKey.LEAVE -> leaveEmpViewModel.openWorkspace()
                                                        EssModuleKey.MY_SHIFT -> saEmpViewModel.openEmployeeSchedule()
                                                        EssModuleKey.DUTY_ROSTER -> drEmpViewModel.openEmployeeRoster()
                                                        EssModuleKey.OVERTIME -> otEmpViewModel.openWorkspace()
                                                        EssModuleKey.OUTDOOR_DUTY -> odEmpViewModel.openEmployeeWorkspace(
                                                            gate.session.hospitalId.orEmpty(),
                                                            gate.session.displayLabel.ifBlank { gate.session.normalizedUserId },
                                                        )
                                                        EssModuleKey.SALARY_SLIPS -> salarySlipEmpViewModel.openEmployeeWorkspace()
                                                        EssModuleKey.LOAN_ADVANCE -> showEmpLoans = true
                                                        EssModuleKey.RESIGNATION_EXIT -> showEmpExit = true
                                                        else -> Unit
                                                    }
                                                },
                                                onOpenQuickCorrection = acrEmpViewModel::openWorkspace,
                                                onOpenQuickLeave = leaveEmpViewModel::openWorkspace,
                                                onOpenQuickLoan = { showEmpLoans = true },
                                                onOpenIdCard = docViewModel::openMyIdCardForSelf,
                                                onOpenEmploymentDocs = docViewModel::openMyDocumentsForSelf,
                                                onChangePasswordClicked = unifiedAuthViewModel::openChangePasswordDialog,
                                                onRevalidateClicked = unifiedAuthViewModel::revalidateOrRefreshActiveSession,
                                                onLogoutClicked = { unifiedAuthViewModel.logout(context) },
                                                onOpenReports = { showEmpReports = true },
                                            )
                                        }
}
