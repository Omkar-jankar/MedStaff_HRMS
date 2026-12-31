package com.example.presentation.reports

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.core.AppContainer
import com.example.models.HrPermissions
import com.example.models.ReportCallerAccess
import com.example.models.ReportConstants
import com.example.models.ReportExportFormat
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.services.GeneratedExportFile
import com.example.services.PdfShareHelper
import com.example.services.ReportPrintAdapter

@Composable
fun ReportsHost(
    container: AppContainer,
    session: UnifiedAuthSession,
    hrPermissions: HrPermissions = HrPermissions(),
    hrAccountActive: Boolean = session.role == UserRole.HOSPITAL_ADMIN,
    hospitalName: String = "",
    snackbarHostState: SnackbarHostState,
    onOpenSalarySlips: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val access = remember(session.uid, session.hospitalId, session.role, session.employeeId, hrPermissions, hrAccountActive, hospitalName) {
        ReportCallerAccess(
            uid = session.uid,
            hospitalId = session.hospitalId.orEmpty(),
            hospitalName = hospitalName,
            role = session.role,
            hrPermissions = hrPermissions,
            hrAccountActive = hrAccountActive,
            employeeId = session.employeeId,
            displayLabel = session.displayLabel,
        )
    }
    val vm: ReportsViewModel = viewModel(
        key = "reports_${session.uid}_${session.hospitalId}_${session.role.name}",
        factory = ReportsViewModel.Factory(
            repository = container.reportsRepository,
            initialAccess = access,
        ),
    )
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(access) {
        vm.updateAccess(access)
    }

    var pendingSaveFile by remember { mutableStateOf<GeneratedExportFile?>(null) }
    val savedMsg = stringResource(R.string.rpt_export_success_save)

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ReportConstants.MIME_PDF),
    ) { uri ->
        val file = pendingSaveFile
        if (uri != null && file != null) {
            PdfShareHelper.writeBytesToSafUri(context, uri, file.bytes)
                .onSuccess { vm.setMessage(savedMsg) }
                .onFailure { ex -> vm.setError(ex.message ?: "Unable to save PDF.") }
        }
        pendingSaveFile = null
    }

    val saveXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ReportConstants.MIME_XLSX),
    ) { uri ->
        val file = pendingSaveFile
        if (uri != null && file != null) {
            PdfShareHelper.writeBytesToSafUri(context, uri, file.bytes)
                .onSuccess { vm.setMessage(savedMsg) }
                .onFailure { ex -> vm.setError(ex.message ?: "Unable to save Excel file.") }
        }
        pendingSaveFile = null
    }

    LaunchedEffect(state.message, state.error) {
        val msg = state.error ?: state.message
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearError()
            vm.clearMessage()
        }
    }

    val activeReport = state.selectedReport
    if (activeReport == null) {
        BackHandler(onBack = onBack)
        ReportsDashboardScreen(
            state = state,
            onSelectTab = vm::selectTab,
            onSelectCategory = vm::selectCategory,
            onOpenReport = vm::openReport,
            onDeleteHistory = vm::deleteHistoryItem,
            onOpenSalarySlips = onOpenSalarySlips,
            onBack = onBack,
        )
    } else {
        ReportDetailScreen(
            reportType = activeReport,
            state = state,
            onUpdateFilter = vm::updateFilter,
            onApplyFilters = vm::applyFilters,
            onResetFilters = vm::resetFilters,
            onSearchChange = vm::setSearchQuery,
            onToggleSort = vm::toggleSort,
            onPageChange = vm::setPage,
            onRefresh = { vm.loadReport(forceRefresh = true) },
            onExportPdf = { vm.generateExport(ReportExportFormat.PDF) },
            onExportExcel = { vm.generateExport(ReportExportFormat.XLSX) },
            onPreviewExport = { exportFile ->
                runCatching {
                    val cached = PdfShareHelper.writeReportCacheFile(context, exportFile.bytes, exportFile.fileName)
                    PdfShareHelper.openFileWithViewer(context, cached, exportFile.mimeType).getOrThrow()
                }.onFailure { ex -> vm.setError(ex.message ?: "No viewer app available.") }
            },
            onSaveExport = { exportFile ->
                pendingSaveFile = exportFile
                if (exportFile.format == ReportExportFormat.PDF) {
                    savePdfLauncher.launch(exportFile.fileName)
                } else {
                    saveXlsxLauncher.launch(exportFile.fileName)
                }
            },
            onShareExport = { exportFile ->
                runCatching {
                    val cached = PdfShareHelper.writeReportCacheFile(context, exportFile.bytes, exportFile.fileName)
                    PdfShareHelper.shareFileViaSharesheet(
                        context = context,
                        file = cached,
                        mimeType = exportFile.mimeType,
                        chooserTitle = "Share ${exportFile.format.label}",
                    ).getOrThrow()
                }.onFailure { ex -> vm.setError(ex.message ?: "Unable to share file.") }
            },
            onPrintPdf = { exportFile ->
                runCatching {
                    val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                    pm.print(
                        exportFile.fileName,
                        ReportPrintAdapter(exportFile.fileName, exportFile.bytes),
                        PrintAttributes.Builder().build(),
                    )
                }.onFailure { ex -> vm.setError(ex.message ?: "Unable to open print service.") }
            },
            onBack = vm::closeReport,
        )
    }
}
