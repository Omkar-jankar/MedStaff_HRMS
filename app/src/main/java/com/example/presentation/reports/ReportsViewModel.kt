package com.example.presentation.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ReportExportHistoryEntity
import com.example.domain.usecase.ReportsEngine
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.GeneratedReportData
import com.example.models.ReportCallerAccess
import com.example.models.ReportCategory
import com.example.models.ReportConstants
import com.example.models.ReportExportFormat
import com.example.models.CentralReportFilterState
import com.example.models.ReportFilterValidationResult
import com.example.models.ReportFilterValidator
import com.example.models.ReportSortDirection
import com.example.models.ReportType
import com.example.repositories.ReportsRepository
import com.example.services.ExcelXlsxExporter
import com.example.services.GeneratedExportFile
import com.example.services.ReportPdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReportsUiState(
    val access: ReportCallerAccess = ReportCallerAccess(),
    val selectedTab: Int = 0, // 0 = Reports, 1 = Export History
    val selectedCategory: ReportCategory? = null,
    val selectedReport: ReportType? = null,
    val filter: CentralReportFilterState = CentralReportFilterState(),
    val appliedFilter: CentralReportFilterState = CentralReportFilterState(),
    val employees: List<Employee> = emptyList(),
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val reportData: GeneratedReportData? = null,
    val currentPage: Int = 0,
    val isLoading: Boolean = false,
    val isExporting: Boolean = false,
    val exportingFormat: ReportExportFormat? = null,
    val readyExport: GeneratedExportFile? = null,
    val exportHistory: List<ReportExportHistoryEntity> = emptyList(),
    val error: String? = null,
    val message: String? = null,
) {
    val totalPages: Int
        get() = ReportsEngine.totalPages(reportData?.rows?.size ?: 0, ReportConstants.PAGE_SIZE)

    val visibleReports: List<ReportType>
        get() {
            val allowed = access.accessibleReports()
            return if (selectedCategory == null) allowed else allowed.filter { it.category == selectedCategory }
        }
}

class ReportsViewModel(
    private val repository: ReportsRepository,
    initialAccess: ReportCallerAccess,
) : ViewModel() {

    private val _state = MutableStateFlow(ReportsUiState(access = initialAccess))
    val state: StateFlow<ReportsUiState> = _state.asStateFlow()

    // Unfiltered base dataset for the currently opened report so search & sort do zero Firestore re-reads.
    private var baseReportData: GeneratedReportData? = null

    init {
        loadMetadataAndHistory()
    }

    fun updateAccess(access: ReportCallerAccess) {
        val current = _state.value.access
        if (current != access) {
            _state.update { it.copy(access = access) }
            loadMetadataAndHistory()
        }
    }

    fun selectTab(tabIndex: Int) {
        _state.update { it.copy(selectedTab = tabIndex) }
        if (tabIndex == 1) refreshHistory()
    }

    fun selectCategory(category: ReportCategory?) {
        _state.update { it.copy(selectedCategory = category) }
    }

    fun openReport(reportType: ReportType) {
        val defaultFilter = CentralReportFilterState()
        baseReportData = null
        _state.update {
            it.copy(
                selectedReport = reportType,
                filter = defaultFilter,
                appliedFilter = defaultFilter,
                reportData = null,
                readyExport = null,
                currentPage = 0,
                error = null,
            )
        }
        loadReport(forceRefresh = false)
    }

    fun closeReport() {
        baseReportData = null
        _state.update {
            it.copy(
                selectedReport = null,
                reportData = null,
                readyExport = null,
                currentPage = 0,
                error = null,
            )
        }
    }

    fun updateFilter(transform: (CentralReportFilterState) -> CentralReportFilterState) {
        _state.update { it.copy(filter = transform(it.filter)) }
    }

    fun applyFilters() {
        val candidate = _state.value.filter
        when (val validation = ReportFilterValidator.validate(candidate)) {
            is ReportFilterValidationResult.Invalid -> {
                _state.update { it.copy(error = validation.message) }
                return
            }
            ReportFilterValidationResult.Valid -> Unit
        }
        _state.update { it.copy(appliedFilter = candidate, currentPage = 0, readyExport = null, error = null) }
        loadReport(forceRefresh = true)
    }

    fun resetFilters() {
        val clean = CentralReportFilterState()
        _state.update { it.copy(filter = clean, appliedFilter = clean, currentPage = 0, readyExport = null, error = null) }
        loadReport(forceRefresh = true)
    }

    fun setSearchQuery(query: String) {
        val nextFilter = _state.value.filter.copy(searchQuery = query)
        val cachedBase = baseReportData
        if (cachedBase != null && cachedBase.reportType == _state.value.selectedReport) {
            val refined = ReportsEngine.applySearchAndSort(
                baseReport = cachedBase,
                searchQuery = query,
                sortColumnIndex = nextFilter.sortColumnIndex,
                sortDirection = nextFilter.sortDirection,
            )
            _state.update {
                it.copy(
                    filter = nextFilter,
                    appliedFilter = nextFilter,
                    reportData = refined,
                    currentPage = 0,
                    readyExport = null,
                )
            }
            return
        }
        _state.update {
            it.copy(filter = nextFilter, appliedFilter = nextFilter, currentPage = 0, readyExport = null)
        }
        if (_state.value.selectedReport != null) {
            loadReport(forceRefresh = false)
        }
    }

    fun toggleSort(columnIndex: Int) {
        val current = _state.value.appliedFilter
        val nextDir = if (current.sortColumnIndex == columnIndex && current.sortDirection == ReportSortDirection.ASC) {
            ReportSortDirection.DESC
        } else {
            ReportSortDirection.ASC
        }
        val nextFilter = current.copy(sortColumnIndex = columnIndex, sortDirection = nextDir)
        val cachedBase = baseReportData
        if (cachedBase != null && cachedBase.reportType == _state.value.selectedReport) {
            val refined = ReportsEngine.applySearchAndSort(
                baseReport = cachedBase,
                searchQuery = nextFilter.searchQuery,
                sortColumnIndex = nextFilter.sortColumnIndex,
                sortDirection = nextFilter.sortDirection,
            )
            _state.update {
                it.copy(
                    filter = nextFilter,
                    appliedFilter = nextFilter,
                    reportData = refined,
                    currentPage = 0,
                    readyExport = null,
                )
            }
            return
        }
        _state.update { it.copy(filter = nextFilter, appliedFilter = nextFilter, currentPage = 0, readyExport = null) }
        loadReport(forceRefresh = false)
    }

    fun setPage(page: Int) {
        val maxPage = (_state.value.totalPages - 1).coerceAtLeast(0)
        _state.update { it.copy(currentPage = page.coerceIn(0, maxPage)) }
    }

    fun loadReport(forceRefresh: Boolean = true) {
        val reportType = _state.value.selectedReport ?: return
        val access = _state.value.access
        val filter = _state.value.appliedFilter
        val fetchFilter = filter.copy(searchQuery = "")
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result = repository.loadReport(reportType, access, fetchFilter, forceRefresh)
            result.fold(
                onSuccess = { data ->
                    baseReportData = data
                    val refined = ReportsEngine.applySearchAndSort(
                        baseReport = data,
                        searchQuery = filter.searchQuery,
                        sortColumnIndex = filter.sortColumnIndex,
                        sortDirection = filter.sortDirection,
                    )
                    _state.update {
                        it.copy(
                            isLoading = false,
                            reportData = refined,
                            currentPage = 0,
                            error = null,
                        )
                    }
                },
                onFailure = { ex ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = ex.message ?: "Unable to load report.",
                        )
                    }
                },
            )
        }
    }

    fun generateExport(format: ReportExportFormat, onReady: ((GeneratedExportFile) -> Unit)? = null) {
        val report = _state.value.reportData ?: return
        val access = _state.value.access
        if (!access.canExportReport(report.reportType)) {
            _state.update { it.copy(error = "You do not have export permission for this report.") }
            return
        }
        _state.update { it.copy(isExporting = true, exportingFormat = format, error = null) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    when (format) {
                        ReportExportFormat.PDF -> ReportPdfExporter.export(report)
                        ReportExportFormat.XLSX -> ExcelXlsxExporter.export(report)
                    }
                }
            }
            result.fold(
                onSuccess = { exportFile ->
                    repository.recordExportHistory(access, report, exportFile)
                    refreshHistory()
                    _state.update {
                        it.copy(
                            isExporting = false,
                            exportingFormat = null,
                            readyExport = exportFile,
                            message = "${exportFile.format.label} generated: ${exportFile.fileName}",
                        )
                    }
                    onReady?.invoke(exportFile)
                },
                onFailure = { ex ->
                    _state.update {
                        it.copy(
                            isExporting = false,
                            exportingFormat = null,
                            error = ex.message ?: "Failed to generate ${format.label} file.",
                        )
                    }
                },
            )
        }
    }

    fun refreshHistory() {
        val access = _state.value.access
        if (access.hospitalId.isBlank() || access.uid.isBlank()) return
        viewModelScope.launch {
            val items = runCatching { repository.getExportHistory(access.hospitalId, access.uid) }.getOrDefault(emptyList())
            _state.update { it.copy(exportHistory = items) }
        }
    }

    fun deleteHistoryItem(exportId: String) {
        viewModelScope.launch {
            runCatching { repository.deleteExportHistory(exportId) }
            refreshHistory()
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun setMessage(msg: String) {
        _state.update { it.copy(message = msg) }
    }

    fun setError(err: String) {
        _state.update { it.copy(error = err) }
    }

    private fun loadMetadataAndHistory() {
        val access = _state.value.access
        if (access.hospitalId.isBlank()) return
        viewModelScope.launch {
            val (emps, depts, desigs) = runCatching { repository.loadFilterOptions(access) }
                .getOrDefault(Triple(emptyList(), emptyList(), emptyList()))
            val history = runCatching { repository.getExportHistory(access.hospitalId, access.uid) }
                .getOrDefault(emptyList())
            _state.update {
                it.copy(
                    employees = emps,
                    departments = depts,
                    designations = desigs,
                    exportHistory = history,
                )
            }
        }
    }

    class Factory(
        private val repository: ReportsRepository,
        private val initialAccess: ReportCallerAccess,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ReportsViewModel(repository, initialAccess) as T
    }
}
