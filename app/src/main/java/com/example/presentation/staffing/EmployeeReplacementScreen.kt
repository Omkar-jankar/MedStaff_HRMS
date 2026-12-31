package com.example.presentation.staffing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.ReplacementRequest

/**
 * Strictly read-only employee view of their own shift replacement history.
 * Zero approve, reject, execute, swap, create, edit, or cancel controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeReplacementScreen(
    requests: List<ReplacementRequest>,
    selfEmployeeId: String?,
    selfUserId: String,
    onBackClicked: () -> Unit,
) {
    BackHandler(onBack = onBackClicked)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stf_employee_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("stf_emp_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).widthIn(max = 640.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.stf_employee_readonly_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (requests.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.stf_employee_empty_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.stf_employee_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(requests, key = { it.id }) { req ->
                    val isReplacementDuty = (!selfEmployeeId.isNullOrBlank() && req.replacementEmployeeId == selfEmployeeId) ||
                        (selfUserId.isNotBlank() && req.replacementEmployeeUserId == selfUserId)
                    Card(modifier = Modifier.fillMaxWidth().testTag("stf_emp_rpl_${req.id}")) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (isReplacementDuty) stringResource(R.string.stf_role_replacement_duty) else stringResource(R.string.stf_role_original_duty),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(text = req.parsedStatus().label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                            }
                            Text(
                                text = "${req.shiftCode} (${req.shiftName}) · ${req.dutyDateIso}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${req.originalEmployeeName} → ${req.replacementEmployeeName}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "Reason: ${req.replacementReason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
