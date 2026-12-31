package com.example.presentation.payroll

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.SalarySlipConstants
import com.example.services.PdfShareHelper
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusWarningFg

@Composable
fun SalarySlipWorkspaceHost(
    viewModel: SalarySlipViewModel,
    onBackClicked: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // SAF CreateDocument launcher — zero broad storage permissions!
    val safPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri -> viewModel.onSafSaveResult(context, uri) }

    val safCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> viewModel.onSafSaveResult(context, uri) }

    LaunchedEffect(state.pendingSafExport) {
        val req = state.pendingSafExport ?: return@LaunchedEffect
        if (req.mimeType == "text/csv") {
            safCsvLauncher.launch(req.fileName)
        } else {
            safPdfLauncher.launch(req.fileName)
        }
    }

    when (state.screen) {
        SalarySlipScreen.None -> Unit
        SalarySlipScreen.EmployeeWorkspace -> EmployeeSalarySlipScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onGeneratePreview = { rec -> viewModel.generateAndPreviewSlip(context, rec) },
            onCheckQrStatus = viewModel::recordQrVerificationCheck,
            onBackClicked = onBackClicked,
        )
        SalarySlipScreen.AdminWorkspace -> AdminSalarySlipScreen(
            state = state,
            onSelectTab = viewModel::selectAdminTab,
            onSelectRun = viewModel::selectRun,
            onUpdateSearch = viewModel::updateSearch,
            onUpdateDeptFilter = viewModel::updateDeptFilter,
            onUpdateDesigFilter = viewModel::updateDesigFilter,
            onUpdatePaymentFilter = viewModel::updatePaymentFilter,
            onGenerateSlip = { rec, newVer, reason ->
                viewModel.generateAndPreviewSlip(context, rec, issueNewVersion = newVer, versionReason = reason)
            },
            onBulkGenerate = { viewModel.bulkGenerateForSelectedRun(context) },
            onDismissBulkResult = viewModel::dismissBulkResult,
            onOpenHistory = viewModel::openSlipHistory,
            onCloseHistory = viewModel::closeSlipHistory,
            onSelectReportCategory = viewModel::selectReportCategory,
            onUpdateReportFilters = viewModel::updateReportFilters,
            onExportReportCsv = viewModel::exportActiveReportCsv,
            onExportReportPdf = viewModel::exportActiveReportPdf,
            onUpdatePaymentStatus = viewModel::updatePaymentStatus,
            onUpdateConfigForm = viewModel::updateConfigForm,
            onSaveConfig = viewModel::saveConfig,
            onBackClicked = onBackClicked,
        )
    }

    val pdfBytes = state.previewPdfBytes
    if (pdfBytes != null) {
        PdfPreviewDialog(
            title = state.previewTitle.ifBlank { "Salary Slip Preview" },
            fileName = state.previewFileName,
            pdfBytes = pdfBytes,
            onSaveSaf = viewModel::requestSavePreviewViaSaf,
            onShare = { viewModel.sharePreviewPdf(context) },
            onOpenViewer = { viewModel.openPreviewInViewer(context) },
            onDismiss = viewModel::dismissPreview,
        )
    }
}

@Composable
private fun PdfPreviewDialog(
    title: String,
    fileName: String,
    pdfBytes: ByteArray,
    onSaveSaf: () -> Unit,
    onShare: () -> Unit,
    onOpenViewer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var previewBitmap by remember(pdfBytes) { mutableStateOf<Bitmap?>(null) }
    var pageCount by remember(pdfBytes) { mutableStateOf(0) }

    LaunchedEffect(pdfBytes) {
        runCatching {
            val file = PdfShareHelper.writeSecureCacheFile(context, pdfBytes, fileName, isReport = false)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pageCount = renderer.pageCount
                    if (renderer.pageCount > 0) {
                        val page = renderer.openPage(0)
                        val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        previewBitmap = bmp
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pages: ${if (pageCount > 0) pageCount else 1} | Remote storage: ${SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS}", style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = title,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    )
                } ?: Text("PDF generated (${pdfBytes.size} bytes). Use Save, Share, or Open Viewer below.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onSaveSaf,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("pdf_preview_save_button"),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null)
                        Text(" Save")
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("pdf_preview_share_button"),
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null)
                        Text(" Share")
                    }
                }
                OutlinedButton(
                    onClick = onOpenViewer,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pdf_preview_open_viewer_button"),
                ) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = null)
                    Text(" Open in PDF Viewer")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
