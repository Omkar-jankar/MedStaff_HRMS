package com.example.presentation.reports

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.ReportsEngine
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.ReportColumnType
import com.example.models.ReportConstants
import com.example.models.ReportExportFormat
import com.example.models.CentralReportFilterState
import com.example.models.ReportSortDirection
import com.example.models.ReportType
import com.example.services.GeneratedExportFile
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportDetailScreen(
    reportType: ReportType,
    state: ReportsUiState,
    onUpdateFilter: ((CentralReportFilterState) -> CentralReportFilterState) -> Unit,
    onApplyFilters: () -> Unit,
    onResetFilters: () -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleSort: (Int) -> Unit,
    onPageChange: (Int) -> Unit,
    onRefresh: () -> Unit,
    onExportPdf: () -> Unit,
    onExportExcel: () -> Unit,
    onPreviewExport: (GeneratedExportFile) -> Unit,
    onSaveExport: (GeneratedExportFile) -> Unit,
    onShareExport: (GeneratedExportFile) -> Unit,
    onPrintPdf: (GeneratedExportFile) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var showFilters by remember { mutableStateOf(false) }

    val report = state.reportData
    val allRows = report?.rows.orEmpty()
    val pageRows = remember(allRows, state.currentPage) {
        ReportsEngine.paginate(allRows, state.currentPage, ReportConstants.PAGE_SIZE)
    }
    val canExport = state.access.canExportReport(reportType)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = reportType.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.rpt_total_records, allRows.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("rpt_detail_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.rpt_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testTag("rpt_filter_toggle"),
                    ) {
                        Icon(Icons.Outlined.FilterList, contentDescription = stringResource(R.string.rpt_filters_title))
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("rpt_refresh_btn")) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.rpt_refresh))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            if (canExport && report != null && !state.isLoading) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.readyExport?.let { ready ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.rpt_export_ready, ready.format.label, ready.rowCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        IconButton(onClick = { onPreviewExport(ready) }, modifier = Modifier.testTag("rpt_action_preview")) {
                                            Icon(Icons.Outlined.OpenInNew, contentDescription = stringResource(R.string.rpt_preview_pdf), modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onSaveExport(ready) }, modifier = Modifier.testTag("rpt_action_save")) {
                                            Icon(Icons.Outlined.Download, contentDescription = stringResource(R.string.rpt_save_file), modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onShareExport(ready) }, modifier = Modifier.testTag("rpt_action_share")) {
                                            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.rpt_share_file), modifier = Modifier.size(18.dp))
                                        }
                                        if (ready.format == ReportExportFormat.PDF) {
                                            IconButton(onClick = { onPrintPdf(ready) }, modifier = Modifier.testTag("rpt_action_print")) {
                                                Icon(Icons.Outlined.Print, contentDescription = stringResource(R.string.rpt_print_pdf), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onExportPdf,
                                enabled = !state.isExporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rpt_btn_pdf"),
                                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.rpt_export_pdf))
                            }
                            Button(
                                onClick = onExportExcel,
                                enabled = !state.isExporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rpt_btn_excel"),
                                colors = ButtonDefaults.buttonColors(containerColor = MedicalTeal),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.rpt_export_excel))
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 900.dp),
            ) {
                if (state.isExporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.rpt_exporting, state.exportingFormat?.label ?: "file"),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                // Expandable Filter Panel
                AnimatedVisibility(visible = showFilters) {
                    ReportFilterPanel(
                        reportType = reportType,
                        state = state,
                        onUpdateFilter = onUpdateFilter,
                        onApply = {
                            showFilters = false
                            onApplyFilters()
                        },
                        onReset = onResetFilters,
                    )
                }

                // Search Bar
                OutlinedTextField(
                    value = state.filter.searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("rpt_search_input"),
                    placeholder = { Text(stringResource(R.string.rpt_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )

                // Warnings
                if (report != null) {
                    if (report.isFromCache) {
                        StatusBanner(
                            text = if (report.isCacheStale) stringResource(R.string.rpt_stale_banner) else stringResource(R.string.rpt_offline_banner),
                        )
                    }
                    if (report.hasPendingRecords) {
                        StatusBanner(text = stringResource(R.string.rpt_pending_banner))
                    }
                }

                if (state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.rpt_loading), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else if (report == null || report.rows.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.error ?: stringResource(R.string.rpt_empty_rows),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    // Summary KPI Strip
                    if (report.summaryMetrics.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            report.summaryMetrics.forEach { metric ->
                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text(
                                            text = metric.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = metric.value,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Horizontally scrollable table
                    val hScroll = rememberScrollState()
                    val colWidth = 124.dp

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(hScroll)
                                .background(NavyPrimary, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                                .padding(vertical = 8.dp, horizontal = 8.dp),
                        ) {
                            report.columns.forEachIndexed { idx, col ->
                                val isSorted = state.appliedFilter.sortColumnIndex == idx
                                val arrow = if (isSorted) {
                                    if (state.appliedFilter.sortDirection == ReportSortDirection.ASC) " ▲" else " ▼"
                                } else ""
                                Text(
                                    text = "${col.label}$arrow",
                                    color = PureWhite,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = if (col.type in setOf(ReportColumnType.NUMBER, ReportColumnType.CURRENCY_INR, ReportColumnType.PERCENT)) {
                                        TextAlign.End
                                    } else {
                                        TextAlign.Start
                                    },
                                    modifier = Modifier
                                        .width(colWidth)
                                        .clickable { onToggleSort(idx) }
                                        .padding(horizontal = 4.dp),
                                )
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("rpt_data_table"),
                        ) {
                            itemsIndexed(pageRows, key = { idx, r -> "${r.id}_$idx" }) { idx, row ->
                                Row(
                                    modifier = Modifier
                                        .horizontalScroll(hScroll)
                                        .background(
                                            if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                            else MaterialTheme.colorScheme.surface,
                                        )
                                        .padding(vertical = 10.dp, horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    report.columns.forEachIndexed { cIdx, col ->
                                        val raw = row.cells.getOrElse(cIdx) { "" }
                                        val formatted = when (col.type) {
                                            ReportColumnType.CURRENCY_INR -> SalarySlipFormatter.formatInrIndian(raw)
                                            ReportColumnType.PERCENT -> if (raw.endsWith("%")) raw else "$raw%"
                                            else -> raw
                                        }
                                        Text(
                                            text = formatted,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = if (col.type in setOf(ReportColumnType.NUMBER, ReportColumnType.CURRENCY_INR, ReportColumnType.PERCENT)) {
                                                TextAlign.End
                                            } else {
                                                TextAlign.Start
                                            },
                                            modifier = Modifier
                                                .width(colWidth)
                                                .padding(horizontal = 4.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }

                        // Pagination Bar
                        if (state.totalPages > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = { onPageChange(state.currentPage - 1) },
                                    enabled = state.currentPage > 0,
                                ) {
                                    Text(stringResource(R.string.rpt_prev_page))
                                }
                                Text(
                                    text = stringResource(R.string.rpt_page_label, state.currentPage + 1, state.totalPages),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                OutlinedButton(
                                    onClick = { onPageChange(state.currentPage + 1) },
                                    enabled = state.currentPage < state.totalPages - 1,
                                ) {
                                    Text(stringResource(R.string.rpt_next_page))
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
private fun ReportFilterPanel(
    reportType: ReportType,
    state: ReportsUiState,
    onUpdateFilter: ((CentralReportFilterState) -> CentralReportFilterState) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
) {
    val f = state.filter
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.rpt_filters_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

            if (reportType.supportsDateRange) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = f.dateFromIso,
                        onValueChange = { v -> onUpdateFilter { it.copy(dateFromIso = v) } },
                        label = { Text(stringResource(R.string.rpt_date_from), maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("rpt_filter_from"),
                    )
                    OutlinedTextField(
                        value = f.dateToIso,
                        onValueChange = { v -> onUpdateFilter { it.copy(dateToIso = v) } },
                        label = { Text(stringResource(R.string.rpt_date_to), maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("rpt_filter_to"),
                    )
                }
            }
            if (reportType.supportsMonthYear) {
                OutlinedTextField(
                    value = f.monthYear,
                    onValueChange = { v -> onUpdateFilter { it.copy(monthYear = v) } },
                    label = { Text(stringResource(R.string.rpt_month_year)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (reportType.supportsSalaryPeriodFilter) {
                OutlinedTextField(
                    value = f.salaryPeriodCode,
                    onValueChange = { v -> onUpdateFilter { it.copy(salaryPeriodCode = v) } },
                    label = { Text(stringResource(R.string.rpt_salary_period)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (reportType.supportsDepartmentFilter && state.departments.isNotEmpty() && !state.access.isEmployee) {
                SimpleDropdownPicker(
                    label = stringResource(R.string.rpt_filter_department),
                    selectedLabel = state.departments.find { it.id == f.departmentId }?.name ?: stringResource(R.string.rpt_all_option),
                    options = listOf("" to stringResource(R.string.rpt_all_option)) + state.departments.map { it.id to it.name },
                    onSelected = { id -> onUpdateFilter { it.copy(departmentId = id) } },
                )
            }
            if (reportType.supportsDesignationFilter && state.designations.isNotEmpty() && !state.access.isEmployee) {
                SimpleDropdownPicker(
                    label = stringResource(R.string.rpt_filter_designation),
                    selectedLabel = state.designations.find { it.id == f.designationId }?.title ?: stringResource(R.string.rpt_all_option),
                    options = listOf("" to stringResource(R.string.rpt_all_option)) + state.designations.map { it.id to it.title },
                    onSelected = { id -> onUpdateFilter { it.copy(designationId = id) } },
                )
            }
            if (reportType.supportsEmployeeFilter && state.employees.isNotEmpty() && !state.access.isEmployee) {
                SimpleDropdownPicker(
                    label = stringResource(R.string.rpt_filter_employee),
                    selectedLabel = state.employees.find { it.id == f.employeeId }?.fullName ?: stringResource(R.string.rpt_all_option),
                    options = listOf("" to stringResource(R.string.rpt_all_option)) + state.employees.map { it.id to "${it.employeeCode} · ${it.fullName}" },
                    onSelected = { id -> onUpdateFilter { it.copy(employeeId = id) } },
                )
            }
            if (reportType.supportsAttendanceStatusFilter) {
                val attOpts = listOf("", "PRESENT", "ABSENT", "HALF_DAY", "LATE", "PENDING_VALIDATION")
                SimpleDropdownPicker(
                    label = stringResource(R.string.rpt_filter_attendance_status),
                    selectedLabel = f.attendanceStatus.ifBlank { stringResource(R.string.rpt_all_option) },
                    options = attOpts.map { it to it.ifBlank { stringResource(R.string.rpt_all_option) } },
                    onSelected = { v -> onUpdateFilter { it.copy(attendanceStatus = v) } },
                )
            }
            if (reportType.supportsApprovalStatusFilter) {
                val statusOpts = listOf("", "ACTIVE", "INACTIVE", "APPROVED", "PENDING", "REJECTED", "DRAFT", "FINALIZED", "PAID", "OPEN", "CLOSED", "PUBLISHED")
                SimpleDropdownPicker(
                    label = stringResource(R.string.rpt_filter_approval_status),
                    selectedLabel = f.approvalStatus.ifBlank { stringResource(R.string.rpt_all_option) },
                    options = statusOpts.map { it to it.ifBlank { stringResource(R.string.rpt_all_option) } },
                    onSelected = { v -> onUpdateFilter { it.copy(approvalStatus = v) } },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onReset, modifier = Modifier.testTag("rpt_reset_filters")) {
                    Text(stringResource(R.string.rpt_reset_filters))
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onApply, modifier = Modifier.testTag("rpt_apply_filters")) {
                    Text(stringResource(R.string.rpt_apply_filters))
                }
            }
        }
    }
}

@Composable
private fun SimpleDropdownPicker(
    label: String,
    selectedLabel: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true },
            enabled = false,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        expanded = false
                        onSelected(id)
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusBanner(text: String) {
    Surface(
        color = StatusWarningBg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = StatusWarningFg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
