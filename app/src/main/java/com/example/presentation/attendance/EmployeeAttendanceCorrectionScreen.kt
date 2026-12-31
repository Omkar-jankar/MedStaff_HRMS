package com.example.presentation.attendance

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.usecase.AttendanceCorrectionPolicy
import com.example.models.AttendanceCorrectionFormInput
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceCorrectionType
import com.example.models.AttendanceRecordStatus
import com.example.models.CorrectionEmployeeTab
import com.example.models.GpsAttendanceRecord
import com.example.models.SupportingDocStatus
import com.example.models.SupportingDocumentMeta
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg
import com.example.ui.theme.StatusReadyFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeAttendanceCorrectionScreen(
    state: CorrectionUiState,
    onSelectTab: (CorrectionEmployeeTab) -> Unit,
    onSelectAttendance: (GpsAttendanceRecord) -> Unit,
    onUpdateForm: ((AttendanceCorrectionFormInput) -> AttendanceCorrectionFormInput) -> Unit,
    onSubmit: () -> Unit,
    onCancel: (AttendanceCorrectionRequest) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current

    // Zero-permission Android Photo Picker & Storage Access Framework metadata extraction
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onUpdateForm { it.copy(supportingDocument = readDocMeta(context, uri, "PHOTO_PROOF")) }
        }
    }
    val safDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onUpdateForm { it.copy(supportingDocument = readDocMeta(context, uri, "OFFICIAL_PROOF")) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.acr_emp_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("acr_emp_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyPrimary,
                    titleContentColor = PureWhite,
                    navigationIconContentColor = PureWhite,
                ),
            )
        },
        modifier = Modifier.testTag("acr_employee_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryTabRow(selectedTabIndex = state.employeeTab.ordinal) {
                CorrectionEmployeeTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("acr_emp_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            when (state.employeeTab) {
                CorrectionEmployeeTab.RAISE -> RaiseCorrectionTab(
                    state = state,
                    onSelectAttendance = onSelectAttendance,
                    onUpdateForm = onUpdateForm,
                    onPickPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onPickDocument = {
                        safDocLauncher.launch(arrayOf("application/pdf", "image/*"))
                    },
                    onSubmit = onSubmit,
                )
                CorrectionEmployeeTab.TRACK -> TrackMyRequestsTab(
                    state = state,
                    onCancel = onCancel,
                )
            }
        }
    }
}

@Composable
private fun RaiseCorrectionTab(
    state: CorrectionUiState,
    onSelectAttendance: (GpsAttendanceRecord) -> Unit,
    onUpdateForm: ((AttendanceCorrectionFormInput) -> AttendanceCorrectionFormInput) -> Unit,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onSubmit: () -> Unit,
) {
    val form = state.form
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPillCustom(
                        label = "PENDING_BACKEND_VALIDATION · DOCS PENDING_STORAGE",
                        containerColor = StatusWarningBg,
                        contentColor = StatusWarningFg,
                    )
                    Text(
                        text = stringResource(R.string.acr_spark_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Step 1: Select own attendance record
        item {
            Text(
                text = stringResource(R.string.acr_select_attendance),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (state.myAttendanceRecords.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        text = stringResource(R.string.acr_no_attendance_history),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.myAttendanceRecords.take(30), key = { it.id }) { rec ->
                        val selected = form.attendanceId == rec.id
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectAttendance(rec) },
                            label = { Text("${rec.effectiveDateIso()} (${rec.parsedAttendanceStatus().label})") },
                            modifier = Modifier.height(48.dp).testTag("acr_select_att_${rec.id}"),
                        )
                    }
                }
            }
        }

        // Step 2: Form fields
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.acr_correction_type),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AttendanceCorrectionType.entries) { type ->
                            FilterChip(
                                selected = form.correctionType == type,
                                onClick = { onUpdateForm { it.copy(correctionType = type) } },
                                label = { Text(type.label) },
                                modifier = Modifier.height(48.dp),
                            )
                        }
                    }

                    if (form.correctionType == AttendanceCorrectionType.INCORRECT_ATTENDANCE_DATE) {
                        OutlinedTextField(
                            value = form.requestedAttendanceDate,
                            onValueChange = { v -> onUpdateForm { it.copy(requestedAttendanceDate = v) } },
                            label = { Text(stringResource(R.string.acr_requested_date)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = form.requestedCheckInTime,
                            onValueChange = { v -> onUpdateForm { it.copy(requestedCheckInTime = v) } },
                            label = { Text(stringResource(R.string.acr_req_checkin)) },
                            placeholder = { Text("09:00") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("acr_req_checkin_input"),
                        )
                        OutlinedTextField(
                            value = form.requestedCheckOutTime,
                            onValueChange = { v -> onUpdateForm { it.copy(requestedCheckOutTime = v) } },
                            label = { Text(stringResource(R.string.acr_req_checkout)) },
                            placeholder = { Text("17:30") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("acr_req_checkout_input"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(R.string.acr_overnight_shift), style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = form.requestedOvernight,
                            onCheckedChange = { v -> onUpdateForm { it.copy(requestedOvernight = v) } },
                        )
                    }

                    if (form.correctionType == AttendanceCorrectionType.INCORRECT_STATUS) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    AttendanceRecordStatus.PRESENT,
                                    AttendanceRecordStatus.LATE,
                                    AttendanceRecordStatus.HALF_DAY,
                                    AttendanceRecordStatus.ABSENT,
                                ),
                            ) { st ->
                                FilterChip(
                                    selected = form.requestedStatus == st,
                                    onClick = { onUpdateForm { it.copy(requestedStatus = st) } },
                                    label = { Text(st.label) },
                                    modifier = Modifier.height(48.dp),
                                )
                            }
                        }
                    }

                    if (form.correctionType == AttendanceCorrectionType.WRONG_SHIFT_REFERENCE && state.shifts.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.shifts, key = { it.id }) { shift ->
                                FilterChip(
                                    selected = form.requestedShiftId == shift.id,
                                    onClick = {
                                        onUpdateForm {
                                            it.copy(
                                                requestedShiftId = shift.id,
                                                requestedShiftName = shift.name,
                                                requestedOvernight = shift.overnight,
                                            )
                                        }
                                    },
                                    label = { Text("${shift.name} (${shift.startTimeLocal}–${shift.endTimeLocal})") },
                                    modifier = Modifier.height(48.dp),
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = form.reason,
                        onValueChange = { v -> onUpdateForm { it.copy(reason = v) } },
                        label = { Text(stringResource(R.string.acr_reason_label)) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("acr_reason_input"),
                    )

                    // Supporting document metadata only (Photo Picker / SAF — zero broad storage permission)
                    Text(
                        text = stringResource(R.string.acr_supporting_doc_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onPickPhoto,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("acr_pick_photo_button"),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.acr_pick_photo))
                        }
                        OutlinedButton(
                            onClick = onPickDocument,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("acr_pick_doc_button"),
                        ) {
                            Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.acr_pick_file))
                        }
                    }
                    form.supportingDocument?.let { doc ->
                        StatusPillCustom(
                            label = "${doc.fileName.take(28)} · ${doc.storageStatus}",
                            containerColor = StatusReadyBg,
                            contentColor = StatusReadyFg,
                        )
                    }

                    state.errorMessage?.let { err ->
                        Text(err, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        onClick = onSubmit,
                        enabled = !state.saving,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("acr_submit_button"),
                    ) {
                        if (state.saving) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.acr_submit_request))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackMyRequestsTab(
    state: CorrectionUiState,
    onCancel: (AttendanceCorrectionRequest) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("acr_emp_track_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.myRequests.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        text = stringResource(R.string.acr_empty_my_requests),
                        modifier = Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(state.myRequests, key = { it.id }) { req ->
                val st = req.parsedStatus()
                FoundationCard(modifier = Modifier.testTag("acr_emp_req_card_${req.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${req.attendanceDate} · ${req.parsedType().label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Original: ${req.originalCheckIn ?: "—"} / ${req.originalCheckOut ?: "—"} → Requested: ${req.requestedCheckIn ?: "—"} / ${req.requestedCheckOut ?: "—"}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            StatusPillCustom(
                                label = st.label,
                                containerColor = correctionStatusBg(st),
                                contentColor = correctionStatusFg(st),
                            )
                        }
                        Text(req.reason, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Docs: ${req.supportingDocumentStatus} · Validation: ${req.validationStatus}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (req.appliedVersion > 0) {
                            Text(
                                text = "Applied v${req.appliedVersion} · Payroll: ${req.payrollImpactStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MedicalTeal,
                            )
                        }
                        req.latestRemarks()?.let { remarks ->
                            Text("Remarks: $remarks", style = MaterialTheme.typography.labelSmall)
                        }
                        if (AttendanceCorrectionPolicy.canCancel(
                                req,
                                req.employeeUserId,
                                state.config.allowEmployeeCancelPending,
                            ) == null
                        ) {
                            OutlinedButton(
                                onClick = { onCancel(req) },
                                modifier = Modifier.height(48.dp).testTag("acr_cancel_${req.id}"),
                            ) {
                                Text(stringResource(R.string.acr_cancel_request))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun readDocMeta(context: Context, uri: Uri, category: String): SupportingDocumentMeta {
    var name = "supporting_document"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
        if (c.moveToFirst()) {
            if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
            if (sizeIdx >= 0) size = c.getLong(sizeIdx)
        }
    }
    return SupportingDocumentMeta(
        fileName = name.take(120),
        mimeType = context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" },
        fileSizeBytes = size.coerceAtLeast(0L),
        category = category,
        storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
    )
}

internal fun correctionStatusBg(status: AttendanceCorrectionStatus) = when (status) {
    AttendanceCorrectionStatus.APPLIED, AttendanceCorrectionStatus.APPROVED -> StatusVerifiedBg
    AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
    AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
    AttendanceCorrectionStatus.APPLYING,
    AttendanceCorrectionStatus.DRAFT,
    -> StatusWarningBg
    AttendanceCorrectionStatus.REJECTED, AttendanceCorrectionStatus.FAILED -> StatusErrorBg
    AttendanceCorrectionStatus.CANCELLED -> StatusReadyBg
}

internal fun correctionStatusFg(status: AttendanceCorrectionStatus) = when (status) {
    AttendanceCorrectionStatus.APPLIED, AttendanceCorrectionStatus.APPROVED -> StatusVerifiedFg
    AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
    AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
    AttendanceCorrectionStatus.APPLYING,
    AttendanceCorrectionStatus.DRAFT,
    -> StatusWarningFg
    AttendanceCorrectionStatus.REJECTED, AttendanceCorrectionStatus.FAILED -> StatusErrorFg
    AttendanceCorrectionStatus.CANCELLED -> StatusReadyFg
}
