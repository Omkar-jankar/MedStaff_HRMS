package com.example.presentation.payroll

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.AdminSalarySlipTab
import com.example.models.BulkSlipGenerationResult
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeSalarySlipTab
import com.example.models.Hospital
import com.example.models.LocalDownloadItem
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollPeriod
import com.example.models.PayrollReportCategory
import com.example.models.PayrollReportMetadata
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.Phase22ReportResult
import com.example.models.ReportFilterState
import com.example.models.SalarySlipAuditAction
import com.example.models.SalarySlipConfig
import com.example.models.SalarySlipConfigFormInput
import com.example.models.SalarySlipHistoryEntry
import com.example.models.SalarySlipRecord
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.HospitalManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.PayrollManagementRepository
import com.example.repositories.SalarySlipCallerAccess
import com.example.repositories.SalarySlipRepository
import com.example.services.PdfShareHelper
import com.example.services.SalarySlipPdfGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

sealed interface SalarySlipScreen {
    data object None : SalarySlipScreen
    data object EmployeeWorkspace : SalarySlipScreen
    data object AdminWorkspace : SalarySlipScreen
}

data class PendingExportPayload(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val slip: SalarySlipRecord? = null,
    val isReport: Boolean = false,
)

data class SalarySlipUiState(
    val screen: SalarySlipScreen = SalarySlipScreen.None,
    val access: SalarySlipCallerAccess = SalarySlipCallerAccess(),
    val hospital: Hospital? = null,
    val isLoading: Boolean = false,
    val progressText: String? = null,
    val message: String? = null,
    val error: String? = null,
    val employeeTab: EmployeeSalarySlipTab = EmployeeSalarySlipTab.CURRENT_SLIP,
    val adminTab: AdminSalarySlipTab = AdminSalarySlipTab.SALARY_SLIPS,
    // Config
    val config: SalarySlipConfig = SalarySlipConfig(),
    val configForm: SalarySlipConfigFormInput = SalarySlipConfigFormInput(),
    // Core reused Phase 21 data
    val periods: List<PayrollPeriod> = emptyList(),
    val runs: List<PayrollRun> = emptyList(),
    val selectedRunId: String = "",
    val runEmployees: List<PayrollEmployeeRecord> = emptyList(),
    val allRunRecordsByRun: Map<String, List<PayrollEmployeeRecord>> = emptyMap(),
    val myPayrollRecords: List<PayrollEmployeeRecord> = emptyList(),
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val employees: List<Employee> = emptyList(),
    // Phase 22 data
    val allSlips: List<SalarySlipRecord> = emptyList(),
    val mySlips: List<SalarySlipRecord> = emptyList(),
    val selectedSlipHistory: List<SalarySlipHistoryEntry> = emptyList(),
    val selectedHistorySlipId: String = "",
    val reportMetadata: List<PayrollReportMetadata> = emptyList(),
    val localDownloads: List<LocalDownloadItem> = emptyList(),
    // Filters
    val searchQuery: String = "",
    val selectedPeriodFilter: String = "",
    val selectedDeptFilter: String = "",
    val selectedDesigFilter: String = "",
    val selectedPaymentFilter: String = "",
    // Reports
    val selectedReportCategory: PayrollReportCategory = PayrollReportCategory.MONTHLY_SUMMARY,
    val reportFilters: ReportFilterState = ReportFilterState(),
    val activeReport: Phase22ReportResult? = null,
    // Bulk result & preview
    val bulkResult: BulkSlipGenerationResult? = null,
    val previewPdfBytes: ByteArray? = null,
    val previewFileName: String = "",
    val previewTitle: String = "",
    val previewSlip: SalarySlipRecord? = null,
    val pendingSafExport: PendingExportPayload? = null,
)

class SalarySlipViewModel(
    private val hospitalId: String,
    private val currentUserId: String,
    private val callerAccess: SalarySlipCallerAccess,
    private val isEmployeeMode: Boolean,
    private val slipRepo: SalarySlipRepository,
    private val payrollRepo: PayrollManagementRepository,
    private val hospitalRepo: HospitalManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val empRepo: EmployeeManagementRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SalarySlipUiState(access = callerAccess))
    val state: StateFlow<SalarySlipUiState> = _state.asStateFlow()

    private var observing = false

    private fun startObserving() {
        if (observing || hospitalId.isBlank()) return
        observing = true

        viewModelScope.launch {
            hospitalRepo.observeHospital(hospitalId).collect { h ->
                _state.update { it.copy(hospital = h) }
            }
        }
        viewModelScope.launch {
            slipRepo.observeConfig(hospitalId).collect { cfg ->
                _state.update {
                    it.copy(
                        config = cfg,
                        configForm = SalarySlipConfigFormInput(
                            numberingPrefix = cfg.numberingPrefix,
                            includePeriodInNumber = cfg.includePeriodInNumber,
                            includeEmployeeCodeInNumber = cfg.includeEmployeeCodeInNumber,
                            enableVerificationQr = cfg.enableVerificationQr,
                            showHospitalLogoIfAvailable = cfg.showHospitalLogoIfAvailable,
                            showHospitalContact = cfg.showHospitalContact,
                            showHospitalRegistration = cfg.showHospitalRegistration,
                            confidentialityNotice = cfg.confidentialityNotice,
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            orgRepo.observeDepartments(hospitalId).collect { d -> _state.update { it.copy(departments = d) } }
        }
        viewModelScope.launch {
            orgRepo.observeDesignations(hospitalId).collect { d -> _state.update { it.copy(designations = d) } }
        }
        viewModelScope.launch {
            payrollRepo.observePeriods(hospitalId).collect { p -> _state.update { it.copy(periods = p) } }
        }
        viewModelScope.launch {
            payrollRepo.observeRuns(hospitalId).collect { runs ->
                _state.update { s ->
                    val finRuns = runs.filter { SalarySlipFormatter.isRunFinalizedForSlip(it) }
                    val chosen = s.selectedRunId.takeIf { id -> runs.any { it.id == id } }
                        ?: finRuns.firstOrNull()?.id
                        ?: runs.firstOrNull()?.id.orEmpty()
                    s.copy(runs = runs, selectedRunId = chosen)
                }
                if (isEmployeeMode) {
                    val runIds = runs.map { it.id }
                    if (runIds.isNotEmpty()) {
                        launch {
                            payrollRepo.observeMyPayrollRecords(hospitalId, currentUserId, runIds).collect { mine ->
                                _state.update { it.copy(myPayrollRecords = mine) }
                            }
                        }
                    }
                } else {
                    runs.forEach { r ->
                        launch {
                            payrollRepo.observeRunEmployees(hospitalId, r.id).collect { emps ->
                                _state.update { s ->
                                    val updated = s.allRunRecordsByRun.toMutableMap()
                                    updated[r.id] = emps
                                    val currentRunEmps = if (s.selectedRunId == r.id) emps else s.runEmployees
                                    s.copy(allRunRecordsByRun = updated, runEmployees = currentRunEmps)
                                }
                                rebuildReportInternal()
                            }
                        }
                    }
                }
            }
        }
        if (isEmployeeMode) {
            viewModelScope.launch {
                slipRepo.observeMySlips(hospitalId, currentUserId).collect { slips ->
                    _state.update { it.copy(mySlips = slips) }
                }
            }
            viewModelScope.launch {
                empRepo.observeEmployees(hospitalId).collect { list ->
                    val selfOnly = list.filter { it.userId == currentUserId }
                    _state.update { it.copy(employees = selfOnly) }
                }
            }
        } else {
            viewModelScope.launch {
                slipRepo.observeAllSlips(hospitalId).collect { slips ->
                    _state.update { it.copy(allSlips = slips) }
                    rebuildReportInternal()
                }
            }
            viewModelScope.launch {
                empRepo.observeEmployees(hospitalId).collect { list ->
                    _state.update { it.copy(employees = list) }
                }
            }
            viewModelScope.launch {
                slipRepo.observeReportMetadata(hospitalId).collect { m ->
                    _state.update { it.copy(reportMetadata = m) }
                }
            }
        }
    }

    fun openEmployeeWorkspace() {
        startObserving()
        _state.update { it.copy(screen = SalarySlipScreen.EmployeeWorkspace) }
    }

    fun openAdminWorkspace() {
        if (!callerAccess.hasAnyAdminSlipAccess()) {
            _state.update { it.copy(error = "You do not have permission to access Salary Slip & Payroll Reports.") }
            return
        }
        startObserving()
        _state.update { it.copy(screen = SalarySlipScreen.AdminWorkspace) }
        rebuildReportInternal()
    }

    fun closeWorkspace() {
        _state.update { it.copy(screen = SalarySlipScreen.None, previewPdfBytes = null, bulkResult = null) }
    }

    fun clearMessages() {
        _state.update { it.copy(message = null, error = null) }
    }

    fun selectEmployeeTab(tab: EmployeeSalarySlipTab) { _state.update { it.copy(employeeTab = tab) } }
    fun selectAdminTab(tab: AdminSalarySlipTab) {
        _state.update { it.copy(adminTab = tab) }
        if (tab == AdminSalarySlipTab.REPORTS) rebuildReportInternal()
    }

    fun updateSearch(q: String) { _state.update { it.copy(searchQuery = q) } }
    fun updatePeriodFilter(code: String) { _state.update { it.copy(selectedPeriodFilter = code) } }
    fun updateDeptFilter(deptId: String) { _state.update { it.copy(selectedDeptFilter = deptId) } }
    fun updateDesigFilter(desigId: String) { _state.update { it.copy(selectedDesigFilter = desigId) } }
    fun updatePaymentFilter(status: String) { _state.update { it.copy(selectedPaymentFilter = status) } }
    fun updateConfigForm(form: SalarySlipConfigFormInput) { _state.update { it.copy(configForm = form) } }

    fun selectRun(runId: String) {
        _state.update { s ->
            s.copy(
                selectedRunId = runId,
                runEmployees = s.allRunRecordsByRun[runId].orEmpty(),
            )
        }
    }

    fun openSlipHistory(slipId: String) {
        _state.update { it.copy(selectedHistorySlipId = slipId, selectedSlipHistory = emptyList()) }
        viewModelScope.launch {
            slipRepo.observeSlipHistory(hospitalId, slipId).collect { list ->
                if (_state.value.selectedHistorySlipId == slipId) {
                    _state.update { it.copy(selectedSlipHistory = list) }
                }
            }
        }
    }

    fun closeSlipHistory() { _state.update { it.copy(selectedHistorySlipId = "", selectedSlipHistory = emptyList()) } }
    fun dismissPreview() { _state.update { it.copy(previewPdfBytes = null, previewSlip = null, previewFileName = "", previewTitle = "") } }
    fun dismissBulkResult() { _state.update { it.copy(bulkResult = null) } }
    fun clearPendingExport() { _state.update { it.copy(pendingSafExport = null) } }

    fun saveConfig() {
        val form = _state.value.configForm
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            slipRepo.saveConfig(hospitalId, form, callerAccess)
                .onSuccess { _state.update { it.copy(isLoading = false, message = "Salary slip settings saved.") } }
                .onFailure { e -> _state.update { it.copy(isLoading = false, error = e.message ?: "Failed to save settings.") } }
        }
    }

    /**
     * Generates or regenerates a finalized salary slip PDF locally WITHOUT recalculating payroll.
     */
    fun generateAndPreviewSlip(
        context: Context,
        record: PayrollEmployeeRecord,
        issueNewVersion: Boolean = false,
        versionReason: String = "",
        adjustmentRefId: String? = null,
    ) {
        val s = _state.value
        val run = s.runs.firstOrNull { it.id == record.payrollRunId }
        if (!SalarySlipFormatter.isRunFinalizedForSlip(run) || !SalarySlipFormatter.isRecordFinalizedForSlip(record)) {
            _state.update { it.copy(error = "Draft or unapproved payroll cannot generate an official salary slip.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, progressText = "Generating salary slip PDF...") }
            try {
                val existing = (s.allSlips + s.mySlips).filter { it.employeePayrollId == record.id }.maxByOrNull { it.version }
                val targetVersion = if (existing == null) 1 else if (issueNewVersion) existing.version + 1 else existing.version
                val previewSlipNo = existing?.takeIf { !issueNewVersion }?.slipNumber
                    ?: SalarySlipFormatter.buildSlipNumber(
                        config = s.config,
                        periodCode = record.periodCode,
                        employeeCode = record.employeeCode,
                        sequence = s.config.nextSequenceNumber,
                        version = targetVersion,
                    )
                val token = if (s.config.enableVerificationQr) SalarySlipFormatter.generateSecureVerificationToken() else null
                val qrPayload = if (token != null) {
                    SalarySlipFormatter.buildNonSensitiveQrPayload(token, previewSlipNo, hospitalId, record.periodCode, targetVersion)
                } else null
                val depts = s.departments.associateBy { it.id }
                val desigs = s.designations.associateBy { it.id }
                val emp = s.employees.firstOrNull { it.id == record.employeeId }
                val periodName = s.periods.firstOrNull { it.id == record.periodId }?.periodName ?: record.periodCode
                val today = LocalDate.now().toString()

                val snapshot = SalarySlipFormatter.buildPdfSnapshot(
                    hospital = s.hospital,
                    employee = emp,
                    departmentsById = depts,
                    designationsById = desigs,
                    record = record,
                    slipNumber = previewSlipNo,
                    version = targetVersion,
                    generatedDateIso = today,
                    config = s.config,
                    periodName = periodName,
                    qrPayload = qrPayload,
                )
                val pdf = withContext(Dispatchers.Default) {
                    SalarySlipPdfGenerator.generateSalarySlipPdf(context, snapshot)
                }
                val savedSlipRes = slipRepo.issueOrRegenerateSlip(
                    hospitalId = hospitalId,
                    run = run!!,
                    record = record,
                    departmentName = snapshot.departmentName,
                    designationName = snapshot.designationName,
                    config = s.config,
                    issueNewVersion = issueNewVersion,
                    versionReason = versionReason,
                    adjustmentRefId = adjustmentRefId,
                    pdfChecksumSha256 = pdf.sha256Checksum,
                    verificationToken = token,
                    access = callerAccess,
                )
                savedSlipRes.onSuccess { slip ->
                    // If repository assigned a different reserved sequence number, re-render PDF with the exact reserved number
                    val finalPdf = if (slip.slipNumber != previewSlipNo) {
                        val qrFinal = if (token != null) {
                            SalarySlipFormatter.buildNonSensitiveQrPayload(token, slip.slipNumber, hospitalId, slip.periodCode, slip.version)
                        } else null
                        withContext(Dispatchers.Default) {
                            SalarySlipPdfGenerator.generateSalarySlipPdf(
                                context,
                                snapshot.copy(slipNumber = slip.slipNumber, slipVersion = slip.version, qrPayload = qrFinal),
                            )
                        }
                    } else pdf

                    _state.update {
                        it.copy(
                            isLoading = false,
                            progressText = null,
                            previewPdfBytes = finalPdf.bytes,
                            previewFileName = finalPdf.suggestedFileName,
                            previewTitle = "Salary Slip ${slip.slipNumber} (v${slip.version})",
                            previewSlip = slip,
                            message = if (issueNewVersion) "Issued new salary slip v${slip.version}." else "Salary slip ready (${slip.slipNumber}).",
                        )
                    }
                }.onFailure { e ->
                    _state.update { it.copy(isLoading = false, progressText = null, error = e.message ?: "Failed to record salary slip.") }
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, progressText = null, error = e.message ?: "PDF generation failed.") }
            }
        }
    }

    fun bulkGenerateForSelectedRun(context: Context) {
        val s = _state.value
        val run = s.runs.firstOrNull { it.id == s.selectedRunId }
        if (!SalarySlipFormatter.isRunFinalizedForSlip(run)) {
            _state.update { it.copy(error = "Bulk generation is allowed only for finalized payroll runs.") }
            return
        }
        val records = s.runEmployees
        if (records.isEmpty()) {
            _state.update { it.copy(error = "No employees found in the selected finalized payroll run.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, progressText = "Bulk generating 0 / ${records.size}...") }
            var ok = 0
            var skipped = 0
            val failed = mutableListOf<String>()
            val depts = s.departments.associateBy { it.id }
            val desigs = s.designations.associateBy { it.id }
            val existingByEmpPayrollId = s.allSlips.associateBy { it.employeePayrollId }

            records.forEachIndexed { idx, rec ->
                _state.update { it.copy(progressText = "Bulk generating ${idx + 1} / ${records.size}...") }
                if (rec.id in existingByEmpPayrollId) {
                    skipped++
                    return@forEachIndexed
                }
                if (!SalarySlipFormatter.isRecordFinalizedForSlip(rec)) {
                    failed += "${rec.employeeName}: Not finalized"
                    return@forEachIndexed
                }
                try {
                    val emp = s.employees.firstOrNull { it.id == rec.employeeId }
                    val token = if (s.config.enableVerificationQr) SalarySlipFormatter.generateSecureVerificationToken() else null
                    val estNo = SalarySlipFormatter.buildSlipNumber(s.config, rec.periodCode, rec.employeeCode, s.config.nextSequenceNumber + ok, 1)
                    val qr = if (token != null) SalarySlipFormatter.buildNonSensitiveQrPayload(token, estNo, hospitalId, rec.periodCode, 1) else null
                    val snap = SalarySlipFormatter.buildPdfSnapshot(
                        hospital = s.hospital, employee = emp, departmentsById = depts, designationsById = desigs,
                        record = rec, slipNumber = estNo, version = 1, generatedDateIso = LocalDate.now().toString(),
                        config = s.config, periodName = run!!.periodName, qrPayload = qr,
                    )
                    val pdf = withContext(Dispatchers.Default) { SalarySlipPdfGenerator.generateSalarySlipPdf(context, snap) }
                    val res = slipRepo.issueOrRegenerateSlip(
                        hospitalId = hospitalId, run = run, record = rec,
                        departmentName = snap.departmentName, designationName = snap.designationName,
                        config = s.config, issueNewVersion = false, versionReason = "", adjustmentRefId = null,
                        pdfChecksumSha256 = pdf.sha256Checksum, verificationToken = token, access = callerAccess,
                    )
                    if (res.isSuccess) ok++ else failed += "${rec.employeeName}: ${res.exceptionOrNull()?.message ?: "Failed"}"
                } catch (e: Exception) {
                    failed += "${rec.employeeName}: ${e.message ?: "Error"}"
                }
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    progressText = null,
                    bulkResult = BulkSlipGenerationResult(ok, skipped, failed),
                    message = "Bulk generation finished: $ok generated, $skipped existing, ${failed.size} failed.",
                )
            }
        }
    }

    fun requestSavePreviewViaSaf() {
        val s = _state.value
        val bytes = s.previewPdfBytes ?: return
        _state.update {
            it.copy(
                pendingSafExport = PendingExportPayload(
                    fileName = s.previewFileName.ifBlank { "SalarySlip.pdf" },
                    mimeType = "application/pdf",
                    bytes = bytes,
                    slip = s.previewSlip,
                    isReport = false,
                ),
            )
        }
    }

    fun onSafSaveResult(context: Context, uri: Uri?) {
        val pending = _state.value.pendingSafExport ?: return
        _state.update { it.copy(pendingSafExport = null) }
        if (uri == null) {
            _state.update { it.copy(message = "Save cancelled.") }
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { PdfShareHelper.writeBytesToSafUri(context, uri, pending.bytes) }
            res.onSuccess {
                val checksum = SalarySlipFormatter.computeSha256Hex(pending.bytes)
                pending.slip?.let { slip ->
                    slipRepo.recordSlipEvent(hospitalId, slip, SalarySlipAuditAction.SALARY_SLIP_DOWNLOADED, pending.fileName, checksum, callerAccess)
                    _state.update { s ->
                        s.copy(
                            localDownloads = listOf(
                                LocalDownloadItem(
                                    id = "${slip.id}_${System.currentTimeMillis()}",
                                    fileName = pending.fileName,
                                    slipNumber = slip.slipNumber,
                                    version = slip.version,
                                    periodCode = slip.periodCode,
                                    savedAtIso = LocalDate.now().toString(),
                                    uriString = uri.toString(),
                                ),
                            ) + s.localDownloads,
                            message = "Saved locally (${pending.fileName}). Remote cloud backup: PENDING_STORAGE.",
                        )
                    }
                } ?: run {
                    _state.update { it.copy(message = "Report exported locally (${pending.fileName}).") }
                }
            }.onFailure { e ->
                _state.update { it.copy(error = e.message ?: "Failed to save file.") }
            }
        }
    }

    fun sharePreviewPdf(context: Context) {
        val s = _state.value
        val bytes = s.previewPdfBytes ?: return
        val fileName = s.previewFileName.ifBlank { "SalarySlip.pdf" }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val file: File = PdfShareHelper.writeSecureCacheFile(context, bytes, fileName, isReport = false)
                    PdfShareHelper.shareFileViaSharesheet(context, file, "application/pdf", "Share Salary Slip PDF").getOrThrow()
                    file
                }
            }
            res.onSuccess {
                s.previewSlip?.let { slip ->
                    slipRepo.recordSlipEvent(hospitalId, slip, SalarySlipAuditAction.SALARY_SLIP_SHARED, fileName, SalarySlipFormatter.computeSha256Hex(bytes), callerAccess)
                }
                _state.update { it.copy(message = "Share sheet opened for $fileName.") }
            }.onFailure { e ->
                _state.update { it.copy(error = e.message ?: "Unable to share PDF.") }
            }
        }
    }

    fun openPreviewInViewer(context: Context) {
        val s = _state.value
        val bytes = s.previewPdfBytes ?: return
        val fileName = s.previewFileName.ifBlank { "SalarySlip.pdf" }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val file = PdfShareHelper.writeSecureCacheFile(context, bytes, fileName, isReport = false)
                    PdfShareHelper.openPdfViewer(context, file).getOrThrow()
                }
            }
            res.onFailure { e -> _state.update { it.copy(error = e.message ?: "No PDF viewer app found.") } }
        }
    }

    fun recordQrVerificationCheck(slip: SalarySlipRecord) {
        viewModelScope.launch {
            slipRepo.recordVerificationAttempt(hospitalId, slip.id, slip.slipNumber, callerAccess)
            _state.update { it.copy(message = "Public QR verification server is NOT_CONFIGURED. QR is LOCAL_REFERENCE_ONLY.") }
        }
    }

    // -------------------------------------------------------------------------
    // REPORTS (15 REPORTS + PDF & CSV EXPORT)
    // -------------------------------------------------------------------------
    fun selectReportCategory(category: PayrollReportCategory) {
        _state.update { it.copy(selectedReportCategory = category) }
        rebuildReportInternal()
    }

    fun updateReportFilters(filters: ReportFilterState) {
        _state.update { it.copy(reportFilters = filters) }
        rebuildReportInternal()
    }

    private fun rebuildReportInternal() {
        val s = _state.value
        val allRecs = s.allRunRecordsByRun.values.flatten()
        val res = SalarySlipFormatter.buildPayrollReport(
            category = s.selectedReportCategory,
            runs = s.runs,
            allRecords = allRecs,
            slips = s.allSlips,
            departmentsById = s.departments.associateBy { it.id },
            designationsById = s.designations.associateBy { it.id },
            filters = s.reportFilters,
        )
        _state.update { it.copy(activeReport = res) }
    }

    fun exportActiveReportCsv() {
        val s = _state.value
        if (!callerAccess.isAdmin && !callerAccess.canExportReports) {
            _state.update { it.copy(error = "You do not have permission to export payroll reports.") }
            return
        }
        val report = s.activeReport ?: return
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        val csv = SalarySlipFormatter.buildReportCsv(report, s.hospital?.name ?: "Hospital", now)
        val bytes = csv.toByteArray(Charsets.UTF_8)
        val checksum = SalarySlipFormatter.computeSha256Hex(bytes)
        val fileName = "PayrollReport_${report.category.name}_${report.periodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")}.csv"
        viewModelScope.launch {
            slipRepo.logReportMetadata(
                hospitalId = hospitalId,
                reportType = report.category.name,
                periodCode = report.periodLabel,
                financialYear = s.reportFilters.financialYear,
                filtersSummary = report.filtersSummary,
                isOfficialFinalized = report.isOfficialFinalized,
                rowCount = report.rows.size,
                exportFormat = "CSV",
                checksumSha256 = checksum,
                access = callerAccess,
            )
            _state.update {
                it.copy(
                    pendingSafExport = PendingExportPayload(
                        fileName = fileName,
                        mimeType = "text/csv",
                        bytes = bytes,
                        isReport = true,
                    ),
                )
            }
        }
    }

    fun exportActiveReportPdf() {
        val s = _state.value
        if (!callerAccess.isAdmin && !callerAccess.canExportReports) {
            _state.update { it.copy(error = "You do not have permission to export payroll reports.") }
            return
        }
        val report = s.activeReport ?: return
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, progressText = "Generating report PDF...") }
            val pdf = withContext(Dispatchers.Default) {
                SalarySlipPdfGenerator.generatePayrollReportPdf(
                    hospitalName = s.hospital?.name ?: "Hospital",
                    hospitalSubtitle = listOfNotNull(s.hospital?.city?.takeIf { it.isNotBlank() }, s.hospital?.state?.takeIf { it.isNotBlank() }).joinToString(", "),
                    report = report,
                    generatedAtIso = now,
                )
            }
            slipRepo.logReportMetadata(
                hospitalId = hospitalId,
                reportType = report.category.name,
                periodCode = report.periodLabel,
                financialYear = s.reportFilters.financialYear,
                filtersSummary = report.filtersSummary,
                isOfficialFinalized = report.isOfficialFinalized,
                rowCount = report.rows.size,
                exportFormat = "PDF",
                checksumSha256 = pdf.sha256Checksum,
                access = callerAccess,
            )
            _state.update {
                it.copy(
                    isLoading = false,
                    progressText = null,
                    pendingSafExport = PendingExportPayload(
                        fileName = pdf.suggestedFileName,
                        mimeType = "application/pdf",
                        bytes = pdf.bytes,
                        isReport = true,
                    ),
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // PAYMENT HISTORY UPDATE (BLOCKS PAID WHILE ON_HOLD)
    // -------------------------------------------------------------------------
    fun updatePaymentStatus(
        record: PayrollEmployeeRecord,
        status: PayrollWorkflowStatus,
        paidAmount: String,
        paidDateIso: String,
        remarks: String,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            slipRepo.updatePaymentStatus(hospitalId, record, status, paidAmount, paidDateIso, remarks, callerAccess)
                .onSuccess { _state.update { it.copy(isLoading = false, message = "Payment status updated to ${status.name}.") } }
                .onFailure { e -> _state.update { it.copy(isLoading = false, error = e.message ?: "Failed to update payment status.") } }
        }
    }
}

class SalarySlipViewModelFactory(
    private val hospitalId: String,
    private val currentUserId: String,
    private val callerAccess: SalarySlipCallerAccess,
    private val isEmployeeMode: Boolean,
    private val slipRepo: SalarySlipRepository,
    private val payrollRepo: PayrollManagementRepository,
    private val hospitalRepo: HospitalManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val empRepo: EmployeeManagementRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SalarySlipViewModel(
        hospitalId = hospitalId,
        currentUserId = currentUserId,
        callerAccess = callerAccess,
        isEmployeeMode = isEmployeeMode,
        slipRepo = slipRepo,
        payrollRepo = payrollRepo,
        hospitalRepo = hospitalRepo,
        orgRepo = orgRepo,
        empRepo = empRepo,
    ) as T
}
