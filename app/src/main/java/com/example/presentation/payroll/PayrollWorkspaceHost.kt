package com.example.presentation.payroll

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun PayrollWorkspaceHost(
    viewModel: PayrollViewModel,
    onBackClicked: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.screen) {
        PayrollScreen.None -> Unit
        PayrollScreen.EmployeeWorkspace -> EmployeeSalaryScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onBackClicked = onBackClicked,
        )
        PayrollScreen.AdminWorkspace -> AdminPayrollDashboardScreen(
            state = state,
            onSelectTab = viewModel::selectAdminTab,
            onUpdateSearch = viewModel::updateSearch,
            onUpdatePolicyForm = viewModel::updatePolicyForm,
            onSavePolicy = viewModel::savePolicy,
            onUpdateComponentForm = viewModel::updateComponentForm,
            onSaveComponent = viewModel::saveComponent,
            onToggleComponentActive = viewModel::toggleComponentActive,
            onUpdateStructureForm = viewModel::updateStructureForm,
            onSaveStructure = viewModel::saveStructure,
            onUpdatePeriodForm = viewModel::updatePeriodForm,
            onCreatePeriod = viewModel::createPeriod,
            onSelectPeriod = viewModel::selectPeriod,
            onUpdatePeriodStatus = viewModel::updatePeriodStatus,
            onSelectRun = viewModel::selectRun,
            onPreviewGenerate = viewModel::previewPayrollGeneration,
            onConfirmGenerate = viewModel::confirmGeneratePayroll,
            onDismissPreview = viewModel::dismissPreview,
            onSubmitRun = viewModel::submitRun,
            onVerifyRun = viewModel::hrVerify,
            onApproveRun = viewModel::approveRun,
            onRejectRun = viewModel::rejectRun,
            onFinalizeRun = viewModel::finalizeRun,
            onHoldSalary = viewModel::holdSalary,
            onReleaseSalary = viewModel::releaseSalary,
            onMarkPaid = viewModel::markPaid,
            onSelectReportType = viewModel::selectReportType,
            onExportCsv = viewModel::exportCsv,
            onDismissCsv = viewModel::dismissCsv,
            onBackClicked = onBackClicked,
        )
    }
}
