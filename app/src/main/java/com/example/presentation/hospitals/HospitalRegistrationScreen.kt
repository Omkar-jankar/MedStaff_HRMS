package com.example.presentation.hospitals

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.models.HospitalStatus
import com.example.models.HospitalType
import com.example.presentation.components.FoundationCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusReadyBg

@Composable
fun HospitalRegistrationScreen(
    formState: HospitalFormState,
    onUpdateForm: ((HospitalFormState) -> HospitalFormState) -> Unit,
    onRegenerateId: () -> Unit,
    onSubmit: () -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onUpdateForm { it.copy(logoUri = uri.toString()) }
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("hospital_form_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("hospital_form_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.hosp_back_cd),
                        )
                    }
                    Text(
                        text = stringResource(
                            if (formState.isEditing) R.string.hosp_edit_title else R.string.hosp_register_title,
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (!formState.errorMessage.isNullOrBlank()) {
                item {
                    FoundationCard {
                        Text(
                            text = formState.errorMessage,
                            color = StatusErrorFg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.hosp_id_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = formState.hospitalId,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                    color = NavyPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            if (!formState.isEditing) {
                                OutlinedButton(
                                    onClick = onRegenerateId,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("regenerate_hospital_id_button"),
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.hosp_regenerate_button))
                                }
                            }
                        }

                        // Hospital Logo Picker
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = StatusReadyBg,
                                modifier = Modifier.size(64.dp),
                            ) {
                                if (!formState.logoUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = formState.logoUri,
                                        contentDescription = stringResource(R.string.hosp_logo_label),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(12.dp)),
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Outlined.AddPhotoAlternate,
                                            contentDescription = null,
                                            tint = NavyPrimary,
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.hosp_logo_label),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("pick_hospital_logo_button"),
                                    ) {
                                        Text(stringResource(R.string.hosp_pick_logo_button))
                                    }
                                    if (!formState.logoUri.isNullOrBlank()) {
                                        IconButton(
                                            onClick = { onUpdateForm { it.copy(logoUri = null) } },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = stringResource(R.string.hosp_remove_logo_cd),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FormField(
                            value = formState.name,
                            onValueChange = { v -> onUpdateForm { it.copy(name = v) } },
                            label = stringResource(R.string.hosp_name_label),
                            error = formState.fieldErrors["name"],
                            testTag = "hosp_name_input",
                        )

                        FormField(
                            value = formState.registrationNumber,
                            onValueChange = { v -> onUpdateForm { it.copy(registrationNumber = v) } },
                            label = stringResource(R.string.hosp_reg_number_label),
                            error = formState.fieldErrors["registrationNumber"],
                            testTag = "hosp_reg_number_input",
                        )

                        Text(
                            text = stringResource(R.string.hosp_type_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HospitalType.entries.forEach { type ->
                                FilterChip(
                                    selected = formState.hospitalType == type,
                                    onClick = { onUpdateForm { it.copy(hospitalType = type) } },
                                    label = { Text(type.label) },
                                    modifier = Modifier.testTag("hosp_type_${type.name.lowercase()}"),
                                )
                            }
                        }

                        FormField(
                            value = formState.email,
                            onValueChange = { v -> onUpdateForm { it.copy(email = v) } },
                            label = stringResource(R.string.hosp_email_label),
                            error = formState.fieldErrors["email"],
                            keyboardType = KeyboardType.Email,
                            testTag = "hosp_email_input",
                        )

                        FormField(
                            value = formState.officialMobile,
                            onValueChange = { v -> onUpdateForm { it.copy(officialMobile = v) } },
                            label = stringResource(R.string.hosp_mobile_label),
                            error = formState.fieldErrors["officialMobile"],
                            keyboardType = KeyboardType.Phone,
                            testTag = "hosp_mobile_input",
                        )

                        FormField(
                            value = formState.contactPerson,
                            onValueChange = { v -> onUpdateForm { it.copy(contactPerson = v) } },
                            label = stringResource(R.string.hosp_contact_person_label),
                            error = formState.fieldErrors["contactPerson"],
                            testTag = "hosp_contact_person_input",
                        )

                        FormField(
                            value = formState.address,
                            onValueChange = { v -> onUpdateForm { it.copy(address = v) } },
                            label = stringResource(R.string.hosp_address_label),
                            error = formState.fieldErrors["address"],
                            testTag = "hosp_address_input",
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FormField(
                                value = formState.city,
                                onValueChange = { v -> onUpdateForm { it.copy(city = v) } },
                                label = stringResource(R.string.hosp_city_label),
                                error = formState.fieldErrors["city"],
                                testTag = "hosp_city_input",
                                modifier = Modifier.weight(1f),
                            )
                            FormField(
                                value = formState.district,
                                onValueChange = { v -> onUpdateForm { it.copy(district = v) } },
                                label = stringResource(R.string.hosp_district_label),
                                error = formState.fieldErrors["district"],
                                testTag = "hosp_district_input",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FormField(
                                value = formState.state,
                                onValueChange = { v -> onUpdateForm { it.copy(state = v) } },
                                label = stringResource(R.string.hosp_state_label),
                                error = formState.fieldErrors["state"],
                                testTag = "hosp_state_input",
                                modifier = Modifier.weight(1f),
                            )
                            FormField(
                                value = formState.pinCode,
                                onValueChange = { v -> onUpdateForm { it.copy(pinCode = v) } },
                                label = stringResource(R.string.hosp_pin_label),
                                error = formState.fieldErrors["pinCode"],
                                keyboardType = KeyboardType.Number,
                                testTag = "hosp_pin_input",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        FormField(
                            value = formState.registrationDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(registrationDateIso = v) } },
                            label = stringResource(R.string.hosp_reg_date_label),
                            error = formState.fieldErrors["registrationDateIso"],
                            testTag = "hosp_reg_date_input",
                        )

                        Text(
                            text = stringResource(R.string.hosp_status_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HospitalStatus.entries.forEach { st ->
                                FilterChip(
                                    selected = formState.status == st,
                                    onClick = { onUpdateForm { it.copy(status = st) } },
                                    label = { Text(st.label) },
                                    modifier = Modifier.testTag("hosp_status_${st.name.lowercase()}"),
                                )
                            }
                        }

                        Button(
                            onClick = onSubmit,
                            enabled = !formState.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("submit_hospital_form_button"),
                        ) {
                            if (formState.isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = PureWhite,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.hosp_saving))
                            } else {
                                Text(
                                    stringResource(
                                        if (formState.isEditing) R.string.hosp_save_changes_button else R.string.hosp_submit_register_button,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    testTag: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = !error.isNullOrBlank(),
        supportingText = if (!error.isNullOrBlank()) ({ Text(error) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
    )
}
