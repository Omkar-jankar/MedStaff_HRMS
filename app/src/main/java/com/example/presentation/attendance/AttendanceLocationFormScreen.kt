package com.example.presentation.attendance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MyLocation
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.AttendanceLocationConfig
import com.example.models.AttendanceLocationFormInput
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceLocationFormScreen(
    editing: AttendanceLocationConfig?,
    saving: Boolean,
    capturingLocation: Boolean,
    errorMessage: String?,
    onUseCurrentGps: ((Double, Double) -> Unit) -> Unit,
    onSubmit: (AttendanceLocationFormInput) -> Unit,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)
    // Never ship hardcoded hospital coordinates; blank on create.
    var form by remember(editing?.id) {
        mutableStateOf(
            if (editing != null) {
                AttendanceLocationFormInput(
                    name = editing.name,
                    addressLabel = editing.addressLabel,
                    latitudeText = editing.latitude.toString(),
                    longitudeText = editing.longitude.toString(),
                    geofenceRadiusMetersText = editing.geofenceRadiusMeters.toString(),
                    maxAccuracyMetersText = editing.maxAccuracyMeters.toString(),
                    maxLocationAgeSecondsText = editing.maxLocationAgeSeconds.toString(),
                    requireLiveSelfie = editing.requireLiveSelfie,
                    blockMockLocations = editing.blockMockLocations,
                    allowOutdoorDuty = editing.allowOutdoorDuty,
                    operatingStartLocal = editing.operatingStartLocal,
                    operatingEndLocal = editing.operatingEndLocal,
                    hospitalTimezone = editing.hospitalTimezone,
                )
            } else {
                AttendanceLocationFormInput()
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (editing == null) R.string.att_loc_add_title else R.string.att_loc_edit_title,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClicked) {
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
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            errorMessage?.let {
                FoundationCard {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            OutlinedTextField(
                value = form.name,
                onValueChange = { form = form.copy(name = it) },
                label = { Text(stringResource(R.string.att_loc_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("att_loc_name_input"),
            )
            OutlinedTextField(
                value = form.addressLabel,
                onValueChange = { form = form.copy(addressLabel = it) },
                label = { Text(stringResource(R.string.att_loc_address)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = {
                    onUseCurrentGps { lat, lon ->
                        form = form.copy(latitudeText = lat.toString(), longitudeText = lon.toString())
                    }
                },
                enabled = !capturingLocation,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("att_loc_use_gps_button"),
            ) {
                if (capturingLocation) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.att_loc_use_current_gps))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = form.latitudeText,
                    onValueChange = { form = form.copy(latitudeText = it) },
                    label = { Text(stringResource(R.string.att_loc_lat)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("att_loc_lat_input"),
                )
                OutlinedTextField(
                    value = form.longitudeText,
                    onValueChange = { form = form.copy(longitudeText = it) },
                    label = { Text(stringResource(R.string.att_loc_lon)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("att_loc_lon_input"),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = form.geofenceRadiusMetersText,
                    onValueChange = { form = form.copy(geofenceRadiusMetersText = it) },
                    label = { Text(stringResource(R.string.att_loc_radius)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("att_loc_radius_input"),
                )
                OutlinedTextField(
                    value = form.maxAccuracyMetersText,
                    onValueChange = { form = form.copy(maxAccuracyMetersText = it) },
                    label = { Text(stringResource(R.string.att_loc_max_accuracy)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = form.maxLocationAgeSecondsText,
                    onValueChange = { form = form.copy(maxLocationAgeSecondsText = it) },
                    label = { Text(stringResource(R.string.att_loc_max_age)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = form.hospitalTimezone,
                    onValueChange = { form = form.copy(hospitalTimezone = it) },
                    label = { Text(stringResource(R.string.att_loc_timezone)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = form.operatingStartLocal,
                    onValueChange = { form = form.copy(operatingStartLocal = it) },
                    label = { Text(stringResource(R.string.att_loc_op_start)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = form.operatingEndLocal,
                    onValueChange = { form = form.copy(operatingEndLocal = it) },
                    label = { Text(stringResource(R.string.att_loc_op_end)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            FoundationCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleRow(stringResource(R.string.att_loc_require_selfie), form.requireLiveSelfie) {
                        form = form.copy(requireLiveSelfie = it)
                    }
                    ToggleRow(stringResource(R.string.att_loc_block_mock), form.blockMockLocations) {
                        form = form.copy(blockMockLocations = it)
                    }
                    ToggleRow(stringResource(R.string.att_loc_allow_outdoor), form.allowOutdoorDuty) {
                        form = form.copy(allowOutdoorDuty = it)
                    }
                }
            }

            Button(
                onClick = { onSubmit(form) },
                enabled = !saving,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("att_loc_save_button"),
            ) {
                if (saving) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = PureWhite, strokeWidth = 2.dp)
                else Text(stringResource(R.string.att_loc_save))
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
