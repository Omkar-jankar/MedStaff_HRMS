package com.example.presentation.attendance

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.domain.usecase.AttendancePolicy
import com.example.models.AttendanceCaptureAction
import com.example.models.AttendanceEmployeeTab
import com.example.models.AttendanceRecordStatus
import com.example.models.OutdoorDutyFormInput
import com.example.models.OutdoorDutyRequest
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
import com.example.utils.DateTimeUtils
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeAttendanceScreen(
    state: AttendanceUiState,
    onSelectTab: (AttendanceEmployeeTab) -> Unit,
    onStartCapture: (AttendanceCaptureAction) -> Unit,
    onSubmitPendingAction: () -> Unit,
    onUpdateOutdoorForm: ((OutdoorDutyFormInput) -> OutdoorDutyFormInput) -> Unit,
    onCancelOutdoorDuty: (OutdoorDutyRequest) -> Unit,
    onDiscardOffline: (Long) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    val context = LocalContext.current
    var pendingPermissionAction by remember { mutableStateOf<AttendanceCaptureAction?>(null) }
    var locationDeniedNote by remember { mutableStateOf<String?>(null) }

    val locPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val target = pendingPermissionAction
        pendingPermissionAction = null
        if (granted && target != null) {
            locationDeniedNote = null
            onStartCapture(target)
        } else {
            locationDeniedNote = context.getString(R.string.att_loc_permission_denied)
        }
    }

    fun requestLocationAndStart(action: AttendanceCaptureAction) {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            locationDeniedNote = null
            onStartCapture(action)
        } else {
            pendingPermissionAction = action
            locPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.att_emp_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("att_emp_back_button")) {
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
        modifier = Modifier.testTag("att_employee_screen"),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SecondaryTabRow(selectedTabIndex = state.employeeTab.ordinal) {
                AttendanceEmployeeTab.entries.forEach { tab ->
                    Tab(
                        selected = state.employeeTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label) },
                        modifier = Modifier.testTag("att_emp_tab_${tab.name.lowercase()}"),
                    )
                }
            }

            if (!state.isOnline) {
                FoundationCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = StatusWarningFg)
                        Text(
                            text = stringResource(R.string.att_offline_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusWarningFg,
                        )
                    }
                }
            }

            when (state.employeeTab) {
                AttendanceEmployeeTab.TODAY -> TodayAttendanceTab(
                    state = state,
                    locationDeniedNote = locationDeniedNote,
                    onStartCheckIn = { requestLocationAndStart(AttendanceCaptureAction.CHECK_IN) },
                    onStartCheckOut = { requestLocationAndStart(AttendanceCaptureAction.CHECK_OUT) },
                    onSubmitPendingAction = onSubmitPendingAction,
                    onDiscardOffline = onDiscardOffline,
                )
                AttendanceEmployeeTab.HISTORY -> EmployeeHistoryTab(state)
                AttendanceEmployeeTab.OUTDOOR_DUTY -> EmployeeOutdoorDutyTab(
                    state = state,
                    onUpdateForm = onUpdateOutdoorForm,
                    onStartCapture = { requestLocationAndStart(AttendanceCaptureAction.OUTDOOR_DUTY) },
                    onSubmit = onSubmitPendingAction,
                    onCancel = onCancelOutdoorDuty,
                )
            }
        }
    }
}

@Composable
private fun TodayAttendanceTab(
    state: AttendanceUiState,
    locationDeniedNote: String?,
    onStartCheckIn: () -> Unit,
    onStartCheckOut: () -> Unit,
    onSubmitPendingAction: () -> Unit,
    onDiscardOffline: (Long) -> Unit,
) {
    val todayRec = state.todayRecord
    val (assignment, shift) = state.todayShiftPair
    val eval = state.geofenceEvaluation

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Honest Spark Free notice
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusPillCustom(
                        label = "PENDING_BACKEND_VALIDATION · SELFIE PENDING_STORAGE",
                        containerColor = StatusWarningBg,
                        contentColor = StatusWarningFg,
                    )
                    Text(
                        text = stringResource(R.string.att_spark_free_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Assigned shift summary
        item {
            FoundationCard(modifier = Modifier.testTag("att_today_shift_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MedicalTeal)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.att_today_shift_label, state.todayIso),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val shiftName = shift?.name ?: assignment?.shiftName
                        val timing = if (shift != null) "${shift.startTimeLocal} – ${shift.endTimeLocal}"
                        else if (assignment != null) "${assignment.startTimeLocal} – ${assignment.endTimeLocal}"
                        else stringResource(R.string.att_no_shift_assigned)
                        Text(
                            text = shiftName?.let { "$it ($timing)" } ?: timing,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (assignment?.overnight == true || shift?.overnight == true) {
                            Text(
                                text = stringResource(R.string.att_overnight_shift_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MedicalTeal,
                            )
                        }
                    }
                }
            }
        }

        // Hospital geofence config status
        if (state.activeLocations.isEmpty() && state.approvedOutdoorForToday == null) {
            item {
                FoundationCard(modifier = Modifier.testTag("att_location_unconfigured_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = StatusErrorFg)
                        Text(
                            text = stringResource(R.string.att_location_not_configured),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusErrorFg,
                        )
                    }
                }
            }
        }

        // Error / permission feedback
        val bannerError = locationDeniedNote ?: state.errorMessage
        if (!bannerError.isNullOrBlank()) {
            item {
                FoundationCard(modifier = Modifier.testTag("att_error_banner")) {
                    Text(
                        text = bannerError,
                        color = StatusErrorFg,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        // Current GPS & distance readout
        if (eval != null) {
            item {
                FoundationCard(modifier = Modifier.testTag("att_geofence_result_card")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = if (eval.isValid) StatusVerifiedFg else StatusErrorFg)
                            StatusPillCustom(
                                label = if (eval.isValid) "INSIDE GEOFENCE" else "BLOCKED",
                                containerColor = if (eval.isValid) StatusVerifiedBg else StatusErrorBg,
                                contentColor = if (eval.isValid) StatusVerifiedFg else StatusErrorFg,
                            )
                        }
                        eval.distanceMeters?.let { dist ->
                            Text(
                                text = stringResource(
                                    R.string.att_distance_label,
                                    String.format(Locale.US, "%.1f", dist),
                                    eval.matchedLocation?.geofenceRadiusMeters ?: 0,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        eval.locationAgeSeconds?.let { age ->
                            Text(
                                text = stringResource(R.string.att_gps_age_accuracy, age, state.currentReading?.accuracyMeters?.toInt() ?: 0),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (eval.riskFlags.isNotEmpty()) {
                            Text(
                                text = "Risk Flags: ${eval.riskFlags.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusWarningFg,
                            )
                        }
                    }
                }
            }
        }

        // Selfie preview & submit step
        val preview = state.capturedSelfiePreview
        val pendingAct = state.pendingAction
        if (preview != null && eval?.isValid == true && pendingAct != null && pendingAct != AttendanceCaptureAction.OUTDOOR_DUTY) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.att_ready_to_submit, pendingAct.name),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = stringResource(R.string.att_selfie_preview_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)),
                        )
                        Button(
                            onClick = onSubmitPendingAction,
                            enabled = !state.saving,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("att_submit_action_button"),
                        ) {
                            if (state.saving) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                            else Text(stringResource(R.string.att_submit_for_validation))
                        }
                    }
                }
            }
        }

        // Today's record status
        item {
            FoundationCard(modifier = Modifier.testTag("att_today_status_card")) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.att_today_status_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (todayRec == null) {
                        Text(
                            text = stringResource(R.string.att_not_checked_in_yet),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val st = todayRec.parsedAttendanceStatus()
                        StatusPillCustom(
                            label = "${st.name} · ${todayRec.parsedValidationStatus().name}",
                            containerColor = statusBg(st),
                            contentColor = statusFg(st),
                        )
                        Text(
                            text = "Check In: ${DateTimeUtils.formatTimestamp(todayRec.checkInTime)} · Selfie: ${todayRec.checkInSelfieStatus}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (todayRec.hasCheckOut()) {
                            Text(
                                text = "Check Out: ${DateTimeUtils.formatTimestamp(todayRec.checkOutTime)} · Worked: ${AttendancePolicy.formatDuration(todayRec.workingMinutes)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onStartCheckIn,
                            enabled = !state.capturingLocation && !state.saving && todayRec == null,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("att_check_in_button"),
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.att_check_in))
                        }
                        OutlinedButton(
                            onClick = onStartCheckOut,
                            enabled = !state.capturingLocation && !state.saving && todayRec != null && !todayRec.hasCheckOut(),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("att_check_out_button"),
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.att_check_out))
                        }
                    }
                }
            }
        }

        // Offline pending queue
        if (state.offlineQueue.isNotEmpty()) {
            item {
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.att_offline_queue_title, state.offlineQueue.size),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        state.offlineQueue.forEach { q ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${q.actionType} · ${q.attendanceDateIso}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text(q.queueStatus, style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                                }
                                OutlinedButton(onClick = { onDiscardOffline(q.localId) }, modifier = Modifier.height(48.dp)) {
                                    Text(stringResource(R.string.att_discard))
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
private fun EmployeeHistoryTab(state: AttendanceUiState) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("att_emp_history_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.myRecords.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        text = stringResource(R.string.att_empty_history),
                        modifier = Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(state.myRecords, key = { it.id }) { r ->
                val st = r.parsedAttendanceStatus()
                FoundationCard(modifier = Modifier.testTag("att_history_card_${r.id}")) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.effectiveDateIso(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            StatusPillCustom(label = st.name, containerColor = statusBg(st), contentColor = statusFg(st))
                        }
                        Text(
                            text = "Shift: ${r.shiftName ?: "—"} · Worked: ${AttendancePolicy.formatDuration(r.workingMinutes)} · Late: ${r.lateMinutes}m",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Validation: ${r.parsedValidationStatus().name} · Selfie: ${r.checkInSelfieStatus}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        r.validationNote?.takeIf { it.isNotBlank() }?.let { note ->
                            Text("Note: $note", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmployeeOutdoorDutyTab(
    state: AttendanceUiState,
    onUpdateForm: ((OutdoorDutyFormInput) -> OutdoorDutyFormInput) -> Unit,
    onStartCapture: () -> Unit,
    onSubmit: () -> Unit,
    onCancel: (OutdoorDutyRequest) -> Unit,
) {
    val form = state.outdoorForm
    val readyForSubmit = state.pendingAction == AttendanceCaptureAction.OUTDOOR_DUTY &&
        state.geofenceEvaluation?.isValid == true &&
        state.capturedSelfiePreview != null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.att_outdoor_form_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.att_outdoor_pending_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = form.dutyDateIso,
                        onValueChange = { v -> onUpdateForm { it.copy(dutyDateIso = v) } },
                        label = { Text(stringResource(R.string.att_outdoor_date)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = form.plannedStartLocal,
                            onValueChange = { v -> onUpdateForm { it.copy(plannedStartLocal = v) } },
                            label = { Text(stringResource(R.string.att_outdoor_start)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = form.plannedEndLocal,
                            onValueChange = { v -> onUpdateForm { it.copy(plannedEndLocal = v) } },
                            label = { Text(stringResource(R.string.att_outdoor_end)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = form.destination,
                        onValueChange = { v -> onUpdateForm { it.copy(destination = v) } },
                        label = { Text(stringResource(R.string.att_outdoor_destination)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("att_outdoor_destination_input"),
                    )
                    OutlinedTextField(
                        value = form.reason,
                        onValueChange = { v -> onUpdateForm { it.copy(reason = v) } },
                        label = { Text(stringResource(R.string.att_outdoor_reason)) },
                        modifier = Modifier.fillMaxWidth().testTag("att_outdoor_reason_input"),
                    )
                    OutlinedTextField(
                        value = form.workDescription,
                        onValueChange = { v -> onUpdateForm { it.copy(workDescription = v) } },
                        label = { Text(stringResource(R.string.att_outdoor_work_desc)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let { err ->
                        Text(err, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = onStartCapture,
                        enabled = !state.capturingLocation,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("att_outdoor_capture_button"),
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.att_outdoor_capture_gps_selfie))
                    }
                    if (readyForSubmit) {
                        Button(
                            onClick = onSubmit,
                            enabled = !state.saving,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("att_outdoor_submit_button"),
                        ) {
                            Text(stringResource(R.string.att_outdoor_submit))
                        }
                    }
                }
            }
        }

        items(state.myOutdoorDutyRequests, key = { it.id }) { req ->
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${req.dutyDateIso} · ${req.destination}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        StatusPillCustom(label = req.status, containerColor = StatusReadyBg, contentColor = StatusReadyFg)
                    }
                    Text(req.reason, style = MaterialTheme.typography.bodySmall)
                    Text("Selfie: ${req.selfieStatus} · Validation: ${req.validationStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    req.reviewNote?.takeIf { it.isNotBlank() }?.let {
                        Text("Manager Note: $it", style = MaterialTheme.typography.labelSmall)
                    }
                    if (req.isPending()) {
                        OutlinedButton(onClick = { onCancel(req) }, modifier = Modifier.height(48.dp)) {
                            Text(stringResource(R.string.att_cancel_request))
                        }
                    }
                }
            }
        }
    }
}

internal fun statusBg(status: AttendanceRecordStatus) = when (status) {
    AttendanceRecordStatus.PRESENT -> StatusVerifiedBg
    AttendanceRecordStatus.LATE, AttendanceRecordStatus.HALF_DAY, AttendanceRecordStatus.PENDING_VALIDATION, AttendanceRecordStatus.INCOMPLETE -> StatusWarningBg
    AttendanceRecordStatus.ABSENT, AttendanceRecordStatus.REJECTED -> StatusErrorBg
}

internal fun statusFg(status: AttendanceRecordStatus) = when (status) {
    AttendanceRecordStatus.PRESENT -> StatusVerifiedFg
    AttendanceRecordStatus.LATE, AttendanceRecordStatus.HALF_DAY, AttendanceRecordStatus.PENDING_VALIDATION, AttendanceRecordStatus.INCOMPLETE -> StatusWarningFg
    AttendanceRecordStatus.ABSENT, AttendanceRecordStatus.REJECTED -> StatusErrorFg
}
