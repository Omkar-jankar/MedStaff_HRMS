package com.example.presentation.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.DocumentCategory
import com.example.models.DocumentDashboardStats
import com.example.models.DocumentFilter
import com.example.models.DocumentStorageStatus
import com.example.models.DocumentVerificationHistoryEntry
import com.example.models.DocumentVerificationStatus
import com.example.models.Employee
import com.example.models.EmployeeDocument
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.presentation.components.StatusPillCustom
import com.example.presentation.org.OrgDetailRow
import com.example.presentation.org.OrgEmptyCard
import com.example.presentation.org.OrgErrorCard
import com.example.presentation.org.OrgLoadingCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import com.example.utils.DateTimeUtils

@Composable
fun DocumentDashboardScreen(
    title: String,
    documentsState: UiState<List<EmployeeDocument>>,
    filteredDocuments: List<EmployeeDocument>,
    stats: DocumentDashboardStats,
    searchQuery: String,
    selectedFilter: DocumentFilter,
    selectedCategory: DocumentCategory?,
    canManage: Boolean,
    showStats: Boolean,
    employeesForAdd: List<Employee> = emptyList(),
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (DocumentFilter) -> Unit,
    onCategorySelected: (DocumentCategory?) -> Unit,
    onAddDocumentForEmployee: (Employee) -> Unit,
    onDocumentClicked: (EmployeeDocument) -> Unit,
    onRetryClicked: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var showPickEmployeeDialog by remember { mutableStateOf(false) }

    if (showPickEmployeeDialog) {
        AlertDialog(
            onDismissRequest = { showPickEmployeeDialog = false },
            title = { Text(stringResource(R.string.doc_select_employee_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (employeesForAdd.isEmpty()) {
                        Text(stringResource(R.string.doc_no_employees_available))
                    } else {
                        employeesForAdd.take(15).forEach { emp ->
                            OutlinedButton(
                                onClick = {
                                    showPickEmployeeDialog = false
                                    onAddDocumentForEmployee(emp)
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("${emp.fullName} (${emp.employeeCode})")
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPickEmployeeDialog = false }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("document_dashboard_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("document_dashboard_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBackClicked, modifier = Modifier.testTag("doc_list_back_button")) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                        }
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    if (canManage && employeesForAdd.isNotEmpty()) {
                        Button(
                            onClick = {
                                if (employeesForAdd.size == 1) onAddDocumentForEmployee(employeesForAdd.first())
                                else showPickEmployeeDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("doc_add_button"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.org_add_short))
                        }
                    }
                }
            }

            if (showStats) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DocStatCard(stringResource(R.string.doc_stat_total), stats.totalDocuments, Modifier.weight(1f))
                            DocStatCard(stringResource(R.string.doc_stat_pending), stats.pendingVerification, Modifier.weight(1f))
                            DocStatCard(stringResource(R.string.doc_stat_verified), stats.verifiedDocuments, Modifier.weight(1f))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DocStatCard(stringResource(R.string.doc_stat_rejected), stats.rejectedDocuments, Modifier.weight(1f))
                            DocStatCard(stringResource(R.string.doc_stat_archived), stats.archivedDocuments, Modifier.weight(1f))
                            DocStatCard(stringResource(R.string.doc_stat_pending_storage), stats.pendingStorageUploads, Modifier.weight(1f))
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.doc_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("doc_search_input"),
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DocFilterChip(DocumentFilter.ALL, stringResource(R.string.org_filter_all), selectedFilter, onFilterSelected)
                    DocFilterChip(DocumentFilter.PENDING, stringResource(R.string.doc_status_pending), selectedFilter, onFilterSelected)
                    DocFilterChip(DocumentFilter.VERIFIED, stringResource(R.string.doc_status_verified), selectedFilter, onFilterSelected)
                    DocFilterChip(DocumentFilter.REJECTED, stringResource(R.string.doc_status_rejected), selectedFilter, onFilterSelected)
                    DocFilterChip(DocumentFilter.ARCHIVED, stringResource(R.string.doc_status_archived), selectedFilter, onFilterSelected)
                    DocFilterChip(DocumentFilter.PENDING_STORAGE, stringResource(R.string.doc_status_pending_storage), selectedFilter, onFilterSelected)
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { onCategorySelected(null) },
                        label = { Text(stringResource(R.string.doc_all_categories)) },
                    )
                    DocumentCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { onCategorySelected(if (selectedCategory == cat) null else cat) },
                            label = { Text(cat.label) },
                        )
                    }
                }
            }

            when (documentsState) {
                is UiState.Loading -> item { OrgLoadingCard() }
                is UiState.Error -> item { OrgErrorCard(documentsState.message, onRetryClicked) }
                is UiState.Success -> {
                    if (filteredDocuments.isEmpty()) {
                        item {
                            OrgEmptyCard(
                                icon = Icons.Outlined.Description,
                                title = stringResource(R.string.doc_empty_title),
                                desc = stringResource(R.string.doc_empty_desc),
                            )
                        }
                    } else {
                        items(filteredDocuments, key = { "${it.employeeId}_${it.id}" }) { doc ->
                            DocumentListCard(doc = doc, onClick = { onDocumentClicked(doc) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocStatCard(label: String, value: Int, modifier: Modifier = Modifier) {
    FoundationCard(modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun DocFilterChip(
    filter: DocumentFilter,
    label: String,
    selected: DocumentFilter,
    onSelect: (DocumentFilter) -> Unit,
) {
    FilterChip(
        selected = selected == filter,
        onClick = { onSelect(filter) },
        label = { Text(label) },
        modifier = Modifier.testTag("doc_filter_chip_${filter.name.lowercase()}"),
    )
}

@Composable
private fun DocumentListCard(doc: EmployeeDocument, onClick: () -> Unit) {
    val status = doc.parsedVerificationStatus()
    val (bg, fg) = verificationBadgeColors(status)
    FoundationCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("doc_card_${doc.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(doc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(doc.parsedCategory().label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPillCustom(label = status.label, containerColor = bg, contentColor = fg)
                    if (doc.parsedStorageStatus() == DocumentStorageStatus.PENDING_STORAGE) {
                        StatusPillCustom(
                            label = stringResource(R.string.doc_status_pending_storage),
                            containerColor = StatusWarningBg,
                            contentColor = StatusWarningFg,
                        )
                    }
                }
            }
            Text(
                text = "${doc.employeeName} (${doc.employeeCode})",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                color = MaterialTheme.colorScheme.primary,
            )
            doc.maskedDocumentNumber?.takeIf { it.isNotBlank() }?.let { masked ->
                Text(
                    text = stringResource(R.string.doc_masked_num_fmt, masked),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentFormScreen(
    employee: Employee,
    editingDoc: EmployeeDocument?,
    formState: DocumentFormState,
    onUpdateForm: ((DocumentFormState) -> DocumentFormState) -> Unit,
    onFileSelected: (fileName: String, mimeType: String?, sizeBytes: Long, localUri: String) -> Unit,
    onSubmit: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current
    val isEditing = editingDoc != null
    var categoryMenuExpanded by remember { mutableStateOf(false) }

    // Zero-permission Storage Access Framework picker supporting PDF / JPG / JPEG / PNG
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val info = queryOpenableMetadata(context, uri)
            onFileSelected(info.first, info.second, info.third, uri.toString())
        }
    }

    val maskedPreview = remember(formState.category, formState.rawDocumentNumber) {
        DocumentIdCardPolicy.maskDocumentNumber(formState.category, formState.rawDocumentNumber)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("document_form_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("doc_form_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(
                        text = stringResource(if (isEditing) R.string.doc_edit_title else R.string.doc_create_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            item {
                Surface(
                    color = StatusWarningBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("doc_pending_storage_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.doc_storage_warning_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = StatusWarningFg,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.doc_storage_warning_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarningFg,
                            )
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
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("${employee.fullName} (${employee.employeeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }

                        ExposedDropdownMenuBox(
                            expanded = categoryMenuExpanded,
                            onExpandedChange = { categoryMenuExpanded = !categoryMenuExpanded },
                        ) {
                            OutlinedTextField(
                                value = formState.category.label,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.doc_category_label)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .testTag("doc_category_selector"),
                            )
                            ExposedDropdownMenu(
                                expanded = categoryMenuExpanded,
                                onDismissRequest = { categoryMenuExpanded = false },
                            ) {
                                DocumentCategory.entries.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat.label) },
                                        onClick = {
                                            categoryMenuExpanded = false
                                            onUpdateForm { it.copy(category = cat) }
                                        },
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = formState.title,
                            onValueChange = { v -> onUpdateForm { it.copy(title = v, fieldErrors = it.fieldErrors - "title", submitError = null) } },
                            label = { Text(stringResource(R.string.doc_title_label)) },
                            isError = formState.fieldErrors.containsKey("title"),
                            supportingText = formState.fieldErrors["title"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("doc_form_title_input"),
                        )

                        OutlinedTextField(
                            value = formState.rawDocumentNumber,
                            onValueChange = { v -> onUpdateForm { it.copy(rawDocumentNumber = v, fieldErrors = it.fieldErrors - "number") } },
                            label = { Text(stringResource(R.string.doc_number_optional_label)) },
                            supportingText = {
                                Text(
                                    when {
                                        formState.fieldErrors.containsKey("number") -> formState.fieldErrors["number"]!!
                                        maskedPreview != null -> stringResource(R.string.doc_will_be_masked_fmt, maskedPreview)
                                        !formState.existingMaskedNumber.isNullOrBlank() -> stringResource(R.string.doc_current_masked_fmt, formState.existingMaskedNumber)
                                        else -> stringResource(R.string.doc_masking_policy_note)
                                    },
                                )
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("doc_form_number_input"),
                        )

                        OutlinedTextField(
                            value = formState.issueDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(issueDateIso = v, fieldErrors = it.fieldErrors - "issueDate") } },
                            label = { Text(stringResource(R.string.doc_issue_date_label)) },
                            placeholder = { Text("YYYY-MM-DD") },
                            isError = formState.fieldErrors.containsKey("issueDate"),
                            supportingText = formState.fieldErrors["issueDate"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = formState.expiryDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(expiryDateIso = v, fieldErrors = it.fieldErrors - "expiryDate") } },
                            label = { Text(stringResource(R.string.doc_expiry_date_label)) },
                            placeholder = { Text("YYYY-MM-DD") },
                            isError = formState.fieldErrors.containsKey("expiryDate"),
                            supportingText = formState.fieldErrors["expiryDate"]?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedButton(
                            onClick = {
                                filePicker.launch(arrayOf("application/pdf", "image/jpeg", "image/png"))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("doc_pick_file_button"),
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.doc_select_file_action))
                        }

                        formState.fileError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        formState.fileMetadata?.let { meta ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StatusPillCustom(
                                    label = stringResource(R.string.doc_status_pending_storage),
                                    containerColor = StatusWarningBg,
                                    contentColor = StatusWarningFg,
                                )
                                Text(
                                    text = "${meta.fileName} (${formatBytes(meta.sizeBytes)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        formState.submitError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        Button(
                            onClick = onSubmit,
                            enabled = !formState.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("doc_form_submit_button"),
                        ) {
                            if (formState.isSubmitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(if (isEditing) R.string.org_save_changes else R.string.doc_save_action))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentDetailScreen(
    document: EmployeeDocument,
    historyState: UiState<List<DocumentVerificationHistoryEntry>>,
    canManage: Boolean,
    isSelfEmployee: Boolean,
    isBusy: Boolean,
    onEditClicked: (EmployeeDocument) -> Unit,
    onReviewRequested: (DocumentVerificationStatus, String) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)
    var reviewTarget by remember { mutableStateOf<DocumentVerificationStatus?>(null) }
    var remarksInput by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }

    reviewTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewTarget = null; dialogError = null },
            title = {
                Text(
                    when (target) {
                        DocumentVerificationStatus.VERIFIED -> stringResource(R.string.doc_verify_confirm_title)
                        DocumentVerificationStatus.REJECTED -> stringResource(R.string.doc_reject_confirm_title)
                        DocumentVerificationStatus.ARCHIVED -> stringResource(R.string.doc_archive_confirm_title)
                        DocumentVerificationStatus.PENDING -> stringResource(R.string.doc_status_pending)
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            if (target == DocumentVerificationStatus.REJECTED) R.string.doc_reject_reason_hint
                            else R.string.doc_remarks_optional_hint,
                        ),
                    )
                    OutlinedTextField(
                        value = remarksInput,
                        onValueChange = { remarksInput = it; dialogError = null },
                        label = { Text(stringResource(R.string.doc_remarks_label)) },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("doc_review_remarks_input"),
                    )
                    dialogError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (target == DocumentVerificationStatus.REJECTED && remarksInput.trim().length < 5) {
                            dialogError = "Enter a rejection reason (at least 5 characters)."
                            return@Button
                        }
                        val chosen = remarksInput
                        reviewTarget = null
                        remarksInput = ""
                        dialogError = null
                        onReviewRequested(target, chosen)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.testTag("doc_review_confirm_button"),
                ) {
                    Text(target.label)
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewTarget = null; dialogError = null }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    val status = document.parsedVerificationStatus()
    val (bg, fg) = verificationBadgeColors(status)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("document_detail_screen"),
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("doc_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.org_back))
                    }
                    Text(stringResource(R.string.doc_detail_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }

            item {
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
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = PureWhite, modifier = Modifier.size(28.dp))
                            StatusPillCustom(label = status.label, containerColor = bg, contentColor = fg)
                        }
                        Text(document.title, style = MaterialTheme.typography.headlineSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(document.parsedCategory().label, style = MaterialTheme.typography.bodyMedium, color = PureWhite.copy(alpha = 0.88f))
                        Text(
                            "${document.employeeName} • ${document.employeeCode}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = PureWhite.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            if (document.parsedStorageStatus() == DocumentStorageStatus.PENDING_STORAGE) {
                item {
                    Surface(
                        color = StatusWarningBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.doc_storage_warning_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarningFg,
                            )
                        }
                    }
                }
            }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OrgDetailRow(stringResource(R.string.doc_id_label), document.id)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.doc_number_masked_label), document.maskedDocumentNumber ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.doc_issue_date_label), document.issueDateIso ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.doc_expiry_date_label), document.expiryDateIso ?: "—")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.doc_uploaded_date_label), document.uploadedDateIso.ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.doc_uploaded_by_label), document.uploadedByLabel.ifBlank { "—" })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        OrgDetailRow(stringResource(R.string.doc_storage_status_label), document.storageStatus)
                        document.fileName?.let { fn ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            OrgDetailRow(stringResource(R.string.doc_file_label), "$fn (${formatBytes(document.fileSizeBytes)})")
                        }
                        document.verificationRemarks?.takeIf { it.isNotBlank() }?.let { rem ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            OrgDetailRow(stringResource(R.string.doc_remarks_label), rem)
                        }
                    }
                }
            }

            if (canManage && !isSelfEmployee && !document.isArchived()) {
                item {
                    FoundationCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { reviewTarget = DocumentVerificationStatus.VERIFIED },
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("doc_verify_button"),
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.doc_verify_action))
                                }
                                OutlinedButton(
                                    onClick = { reviewTarget = DocumentVerificationStatus.REJECTED },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("doc_reject_button"),
                                ) {
                                    Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.doc_reject_action))
                                }
                            }
                            OutlinedButton(
                                onClick = { onEditClicked(document) },
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("doc_edit_button"),
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.org_edit_action))
                            }
                            OutlinedButton(
                                onClick = { reviewTarget = DocumentVerificationStatus.ARCHIVED },
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("doc_archive_button"),
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.doc_archive_action))
                            }
                            Text(
                                text = stringResource(R.string.doc_no_delete_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (isSelfEmployee) {
                item {
                    FoundationCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = stringResource(R.string.doc_employee_readonly_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.doc_history_title)) }
            item {
                FoundationCard {
                    when (historyState) {
                        is UiState.Loading -> Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.org_loading))
                        }
                        is UiState.Error -> Text(historyState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                        is UiState.Success -> {
                            if (historyState.data.isEmpty()) {
                                Text(stringResource(R.string.org_no_activity), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
                            } else {
                                Column {
                                    historyState.data.forEachIndexed { idx, entry ->
                                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text("${entry.previousStatus} → ${entry.newStatus}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                                entry.remarks?.takeIf { it.isNotBlank() }?.let {
                                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                                }
                                                Text(
                                                    "${entry.actorLabel} (${entry.actorRole}) • ${DateTimeUtils.formatTimestamp(entry.createdAt)}",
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
}

private fun verificationBadgeColors(status: DocumentVerificationStatus) = when (status) {
    DocumentVerificationStatus.VERIFIED -> StatusVerifiedBg to StatusVerifiedFg
    DocumentVerificationStatus.REJECTED -> StatusErrorBg to StatusErrorFg
    DocumentVerificationStatus.ARCHIVED -> StatusWarningBg to StatusWarningFg
    DocumentVerificationStatus.PENDING -> StatusWarningBg to StatusWarningFg
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun queryOpenableMetadata(context: Context, uri: Uri): Triple<String, String?, Long> {
    var name = "document"
    var size = 0L
    val mime = context.contentResolver.getType(uri)
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
        }
    }
    return Triple(name, mime, size)
}
