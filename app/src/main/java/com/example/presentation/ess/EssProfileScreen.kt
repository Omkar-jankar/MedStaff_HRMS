package com.example.presentation.ess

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.EssConstants
import com.example.models.EssEditableField
import com.example.models.EssProfileUpdateFormInput
import com.example.models.UnifiedAuthSession
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun EssProfileContent(
    session: UnifiedAuthSession,
    state: EssUiState,
    onSubmitUpdateRequest: (EssProfileUpdateFormInput) -> Unit,
    onCancelUpdateRequest: (String) -> Unit,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
) {
    val emp = state.employee
    var showRequestDialog by remember { mutableStateOf(false) }

    if (showRequestDialog && emp != null) {
        ProfileUpdateRequestDialog(
            state = state,
            onDismiss = { showRequestDialog = false },
            onSubmit = { input ->
                onSubmitUpdateRequest(input)
                showRequestDialog = false
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .testTag("ess_profile_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.ess_profile_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Badge, contentDescription = null, tint = NavyPrimary)
                            Text(emp?.fullName ?: session.displayLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        StatusPillCustom(
                            label = (emp?.employmentStatus ?: "ACTIVE").replace('_', ' '),
                            containerColor = StatusVerifiedBg,
                            contentColor = StatusVerifiedFg,
                        )
                    }
                    HorizontalDivider()
                    ProfileInfoRow("Employee ID", emp?.employeeCode ?: session.employeeId ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Department", state.departmentName.ifBlank { emp?.departmentId ?: EssConstants.NOT_AVAILABLE })
                    ProfileInfoRow("Designation", state.designationName.ifBlank { emp?.designationId ?: EssConstants.NOT_AVAILABLE })
                    ProfileInfoRow("Joining Date", emp?.joiningDateIso?.ifBlank { EssConstants.NOT_AVAILABLE } ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Employment Type", emp?.employmentType ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Mobile", emp?.phone ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Email", emp?.email ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Date of Birth", emp?.dateOfBirthIso ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Gender", emp?.gender ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Address", emp?.address ?: EssConstants.NOT_AVAILABLE)
                    ProfileInfoRow("Profile Photo", emp?.profilePhotoUploadStatus ?: EssConstants.PENDING_STORAGE)
                }
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = MedicalTeal, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.ess_profile_restricted_note), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item {
            Button(
                onClick = { showRequestDialog = true },
                enabled = emp != null && !state.busy && state.profileRequests.none { it.status == "PENDING" },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ess_request_profile_update_btn"),
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ess_profile_request_btn))
            }
        }
        item {
            Text(stringResource(R.string.ess_profile_history), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (state.profileRequests.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        stringResource(R.string.ess_profile_empty_history),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.profileRequests, key = { it.id }) { req ->
                val (bg, fg) = when (req.status) {
                    "APPROVED" -> StatusVerifiedBg to StatusVerifiedFg
                    "REJECTED" -> StatusErrorBg to StatusErrorFg
                    else -> StatusWarningBg to StatusWarningFg
                }
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(req.fieldChanges.keys.joinToString(", "), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            StatusPillCustom(label = req.status, containerColor = bg, contentColor = fg)
                        }
                        Text("Reason: ${req.reason}", style = MaterialTheme.typography.bodySmall)
                        req.fieldChanges.forEach { (k, v) ->
                            val oldV = req.previousValues[k].orEmpty().ifBlank { "—" }
                            Text("$k: $oldV → $v", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (req.reviewRemarks.isNotBlank()) {
                            Text("Remarks: ${req.reviewRemarks}", style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                        }
                        Text("Validation: ${req.backendValidationStatus}", style = MaterialTheme.typography.labelSmall, color = MedicalTeal)
                        if (req.status == "PENDING") {
                            OutlinedButton(
                                onClick = { onCancelUpdateRequest(req.id) },
                                modifier = Modifier.height(48.dp),
                            ) { Text(stringResource(R.string.ess_cancel)) }
                        }
                    }
                }
            }
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onChangePasswordClicked, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Icon(Icons.Outlined.LockReset, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.auth_change_pw_title))
                    }
                    OutlinedButton(onClick = onRevalidateClicked, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.sa_revalidate_button))
                    }
                    OutlinedButton(onClick = onLogoutClicked, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.sa_logout_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ProfileUpdateRequestDialog(
    state: EssUiState,
    onDismiss: () -> Unit,
    onSubmit: (EssProfileUpdateFormInput) -> Unit,
) {
    val emp = state.employee
    val editable = state.config.editableProfileFields.ifEmpty { EssConstants.DEFAULT_EDITABLE_FIELDS }.toSet()
    var mobile by remember { mutableStateOf(emp?.phone.orEmpty()) }
    var email by remember { mutableStateOf(emp?.email.orEmpty()) }
    var address by remember { mutableStateOf(emp?.address.orEmpty()) }
    var emergency by remember { mutableStateOf("") }
    var photoMeta by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ess_profile_request_btn)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (EssEditableField.MOBILE.name in editable) {
                    OutlinedTextField(value = mobile, onValueChange = { mobile = it }, label = { Text("Mobile Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (EssEditableField.EMAIL.name in editable) {
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (EssEditableField.ADDRESS.name in editable) {
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                }
                if (EssEditableField.EMERGENCY_CONTACT.name in editable) {
                    OutlinedTextField(value = emergency, onValueChange = { emergency = it }, label = { Text("Emergency Contact") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (EssEditableField.PROFILE_PHOTO_META.name in editable) {
                    OutlinedTextField(value = photoMeta, onValueChange = { photoMeta = it }, label = { Text("Photo Metadata Label (PENDING_STORAGE)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason for change *") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(EssProfileUpdateFormInput(mobile, email, address, emergency, photoMeta, reason)) },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.height(48.dp).testTag("ess_profile_submit_btn"),
            ) { Text(stringResource(R.string.ess_submit)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.ess_cancel)) }
        },
    )
}
