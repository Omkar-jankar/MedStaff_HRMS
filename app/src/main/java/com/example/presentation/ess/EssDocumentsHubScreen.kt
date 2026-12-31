package com.example.presentation.ess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.EssConstants
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTeal
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@Composable
fun EssDocumentsHubScreen(
    state: EssUiState,
    onOpenIdCard: () -> Unit,
    onOpenEmploymentDocs: () -> Unit,
    onOpenSalarySlips: () -> Unit,
    onOpenExitDocs: () -> Unit,
    onBack: () -> Unit,
    onOpenReports: (() -> Unit)? = null,
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .testTag("ess_documents_hub_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.ess_back))
                }
                Icon(Icons.Outlined.Description, contentDescription = null, tint = NavyPrimary)
                Text(stringResource(R.string.ess_docs_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = StatusWarningBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = StatusWarningFg, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.ess_docs_storage_note), style = MaterialTheme.typography.labelSmall, color = StatusWarningFg)
                }
            }
        }

        // ID Card
        item {
            FoundationCard(modifier = Modifier.fillMaxWidth().clickable { onOpenIdCard() }) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = NavyPrimary)
                        Column {
                            Text(stringResource(R.string.ess_docs_id_card), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(state.idCard?.cardStatus ?: EssConstants.NOT_AVAILABLE, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    OutlinedButton(onClick = onOpenIdCard, modifier = Modifier.height(48.dp)) { Text("Open") }
                }
            }
        }

        if (onOpenReports != null) {
            item {
                FoundationCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ess_open_reports_card")
                        .clickable { onOpenReports() },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.rpt_dashboard_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.rpt_self_scope_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = onOpenReports, modifier = Modifier.height(48.dp)) {
                            Text("Open")
                        }
                    }
                }
            }
        }

        // Employment & Joining Documents
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ess_docs_emp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onOpenEmploymentDocs, modifier = Modifier.height(48.dp)) { Text("Manage") }
            }
        }
        if (state.employeeDocuments.isEmpty()) {
            item {
                FoundationCard {
                    Text(stringResource(R.string.ess_docs_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(14.dp))
                }
            }
        } else {
            items(state.employeeDocuments, key = { it.id }) { doc ->
                FoundationCard {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("${doc.category} • ${doc.verificationStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPillCustom(label = doc.storageStatus, containerColor = MedicalTealContainer, contentColor = OnMedicalTealContainer)
                    }
                }
            }
        }

        // Finalized Salary Slips
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ess_docs_slips), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onOpenSalarySlips, modifier = Modifier.height(48.dp)) { Text("View PDF") }
            }
        }
        if (state.finalizedSalarySlips.isEmpty()) {
            item {
                FoundationCard {
                    Text(stringResource(R.string.ess_docs_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(14.dp))
                }
            }
        } else {
            items(state.finalizedSalarySlips.take(6), key = { it.id }) { slip ->
                FoundationCard(modifier = Modifier.fillMaxWidth().clickable { onOpenSalarySlips() }) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MedicalTeal)
                            Column {
                                Text("${slip.periodCode} • ${slip.slipNumber}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Net: ₹${slip.netSalary} • ${slip.paymentStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        StatusPillCustom(label = slip.pdfStorageStatus, containerColor = MedicalTealContainer, contentColor = OnMedicalTealContainer)
                    }
                }
            }
        }

        // Exit Documents
        if (state.exitDocuments.isNotEmpty()) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ess_docs_exit), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = onOpenExitDocs, modifier = Modifier.height(48.dp)) { Text("Open Exit") }
                }
            }
            items(state.exitDocuments, key = { it.id }) { doc ->
                FoundationCard {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("${doc.documentNumber} • ${doc.issuedDateIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPillCustom(label = doc.storageStatus, containerColor = MedicalTealContainer, contentColor = OnMedicalTealContainer)
                    }
                }
            }
        }
    }
}
