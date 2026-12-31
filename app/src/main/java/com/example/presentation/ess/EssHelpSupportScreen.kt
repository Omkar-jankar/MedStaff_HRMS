package com.example.presentation.ess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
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
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.MedicalTealContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.OnMedicalTealContainer
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EssHelpSupportScreen(
    state: EssUiState,
    onSubmitSupportRequest: (category: String, subject: String, description: String, priority: String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var showCreate by remember { mutableStateOf(false) }
    val cfg = state.config
    val notConfigured = stringResource(R.string.ess_not_configured)

    if (showCreate) {
        var category by remember { mutableStateOf("HR") }
        var priority by remember { mutableStateOf("MEDIUM") }
        var subject by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var catExp by remember { mutableStateOf(false) }
        var prioExp by remember { mutableStateOf(false) }
        val cats = listOf("HR", "ATTENDANCE", "LEAVE", "PAYROLL", "LOAN", "DOCUMENTS", "IT", "OTHER")
        val prios = listOf("LOW", "MEDIUM", "HIGH", "URGENT")

        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(stringResource(R.string.ess_support_new_btn)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExposedDropdownMenuBox(expanded = catExp, onExpandedChange = { catExp = !catExp }) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Category") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExp) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(expanded = catExp, onDismissRequest = { catExp = false }) {
                            cats.forEach { c ->
                                DropdownMenuItem(text = { Text(c) }, onClick = { category = c; catExp = false })
                            }
                        }
                    }
                    ExposedDropdownMenuBox(expanded = prioExp, onExpandedChange = { prioExp = !prioExp }) {
                        OutlinedTextField(
                            value = priority,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Priority") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = prioExp) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(expanded = prioExp, onDismissRequest = { prioExp = false }) {
                            prios.forEach { p ->
                                DropdownMenuItem(text = { Text(p) }, onClick = { priority = p; prioExp = false })
                            }
                        }
                    }
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description *") }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitSupportRequest(category, subject, desc, priority)
                        showCreate = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier.height(48.dp).testTag("ess_support_submit_btn"),
                ) { Text(stringResource(R.string.ess_submit)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.ess_cancel)) }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .testTag("ess_help_support_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.ess_back))
                }
                Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = NavyPrimary)
                Text(stringResource(R.string.ess_support_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        item {
            FoundationCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.ess_support_contacts), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    SupportLine("HR Contact", cfg.hrContactName.ifBlank { notConfigured })
                    SupportLine("Support Email", cfg.supportEmail.ifBlank { notConfigured })
                    SupportLine("Support Phone", cfg.supportPhone.ifBlank { notConfigured })
                    SupportLine("Support Hours", cfg.supportHours.ifBlank { notConfigured })
                }
            }
        }
        item {
            Button(
                onClick = { showCreate = true },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ess_new_support_btn"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text("  ${stringResource(R.string.ess_support_new_btn)}")
            }
        }
        if (cfg.faqs.isNotEmpty() || cfg.helpArticles.isNotEmpty()) {
            item {
                Text(stringResource(R.string.ess_support_faqs), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(cfg.faqs) { faq ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(faq.question, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(faq.answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(cfg.helpArticles) { art ->
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(art.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(art.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.ess_support_history), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (state.supportRequests.isEmpty()) {
            item {
                FoundationCard {
                    Text(
                        stringResource(R.string.ess_support_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(state.supportRequests, key = { it.id }) { req ->
                val (bg, fg) = when (req.status) {
                    "RESOLVED", "CLOSED" -> StatusVerifiedBg to StatusVerifiedFg
                    "IN_PROGRESS" -> MedicalTealContainer to OnMedicalTealContainer
                    else -> StatusWarningBg to StatusWarningFg
                }
                FoundationCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(req.subject, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            StatusPillCustom(label = req.status, containerColor = bg, contentColor = fg)
                        }
                        Text("${req.category} • Priority: ${req.priority}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(req.description, style = MaterialTheme.typography.bodySmall)
                        if (req.assignedDepartment.isNotBlank()) {
                            Text("Assigned: ${req.assignedDepartment}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (req.responseRemarks.isNotBlank()) {
                            Text("Response: ${req.responseRemarks}", style = MaterialTheme.typography.bodySmall, color = NavyPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
