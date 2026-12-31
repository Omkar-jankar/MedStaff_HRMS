package com.example.presentation.exit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AppContainer
import com.example.models.HrPermissions
import com.example.models.UserRole
import com.example.repositories.ExitCallerAccess

@Composable
fun ExitWorkspaceHost(
    container: AppContainer,
    uid: String,
    hospitalId: String,
    hospitalName: String,
    role: UserRole,
    hrPermissions: HrPermissions = HrPermissions(),
    employeeMode: Boolean,
    onBack: () -> Unit,
) {
    val vm: ExitViewModel = viewModel(
        key = "exit_${if (employeeMode) "emp" else role.name}_${uid}_$hospitalId",
        factory = ExitViewModelFactory(
            container.exitManagementRepository,
            container.employeeManagementRepository,
            container.organizationRepository,
            container.calendarOffRepository,
            container.attendanceRepository,
            container.attendanceCorrectionRepository,
            container.leaveManagementRepository,
            container.overtimeManagementRepository,
            container.payrollManagementRepository,
            container.loanManagementRepository,
        ),
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val isAdmin = role == UserRole.HOSPITAL_ADMIN

    LaunchedEffect(uid, hospitalId, employeeMode) {
        vm.start(
            access = ExitCallerAccess(
                uid = uid,
                role = role,
                hospitalId = hospitalId,
                hrPermissions = hrPermissions,
                hrAccountActive = role == UserRole.HR_MANAGER,
            ),
            employeeMode = employeeMode,
            hospitalName = hospitalName,
        )
    }

    if (employeeMode) {
        EmployeeExitScreen(
            state = state,
            todayIso = vm.todayIso(),
            onBack = onBack,
            onSubmitResignation = vm::submitResignation,
            onRequestWithdrawal = vm::requestWithdrawal,
            onSubmitHandover = vm::submitHandover,
            onSubmitInterview = vm::submitInterview,
            onGenerateDoc = { ex, dt -> vm.generateAndShareExitDocument(ctx, ex, dt) },
            onClearMessages = vm::clearMessages,
        )
    } else {
        AdminExitScreen(
            state = state,
            todayIso = vm.todayIso(),
            canManagePolicy = isAdmin || hrPermissions.resignationPolicyMgmt,
            canReview = isAdmin || hrPermissions.resignationReviewMgmt,
            canApprove = isAdmin || hrPermissions.resignationApprovalMgmt,
            canManageNotice = isAdmin || hrPermissions.noticePeriodMgmt,
            canManageHandover = isAdmin || hrPermissions.handoverMgmt,
            canManageAssets = isAdmin || hrPermissions.assetReturnMgmt,
            canManageInterview = isAdmin || hrPermissions.exitInterviewMgmt,
            canManageClearance = isAdmin || hrPermissions.exitClearanceMgmt,
            canManageSettlement = isAdmin || hrPermissions.finalSettlementMgmt,
            canManageDocuments = isAdmin || hrPermissions.exitDocumentMgmt,
            canViewReports = isAdmin || hrPermissions.exitReportView,
            onBack = onBack,
            onSavePolicy = vm::savePolicy,
            onTogglePolicy = vm::setPolicyEnabled,
            onSaveInterviewConfig = vm::saveInterviewConfig,
            onHrReview = vm::hrReview,
            onAdminDecide = vm::adminDecide,
            onDecideWithdrawal = vm::decideWithdrawal,
            onUpdateNotice = vm::updateNotice,
            onAddHandover = vm::addHandoverTask,
            onReviewHandover = vm::reviewHandover,
            onAddAsset = vm::addAssetReturn,
            onVerifyAsset = vm::verifyAsset,
            onAddClearance = vm::addClearance,
            onUpdateClearance = vm::updateClearance,
            onSaveSettlementDraft = vm::calculateAndSaveSettlementDraft,
            onTransitionSettlement = vm::transitionSettlement,
            onCompleteExit = vm::completeExit,
            onReinstate = vm::reinstateEmployee,
            onGenerateDoc = { ex, dt -> vm.generateAndShareExitDocument(ctx, ex, dt) },
            onGenerateReport = vm::generateReport,
            onExportCsv = { vm.exportReportCsv(ctx, it) },
            onExportPdf = { vm.exportReportPdf(ctx, it) },
            onSearchChange = vm::setSearch,
            onClearMessages = vm::clearMessages,
        )
    }
}
