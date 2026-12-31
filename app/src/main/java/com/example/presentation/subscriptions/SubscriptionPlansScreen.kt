package com.example.presentation.subscriptions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.PlanDurationUnit
import com.example.models.PlanStatus
import com.example.models.SubscriptionConfig
import com.example.models.SubscriptionPlan
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.StatusPillCustom
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg

@Composable
fun SubscriptionPlansScreen(
    plansState: UiState<List<SubscriptionPlan>>,
    config: SubscriptionConfig?,
    planFormState: PlanFormState,
    isBusy: Boolean,
    onCreatePlanClicked: () -> Unit,
    onEditPlanClicked: (SubscriptionPlan) -> Unit,
    onTogglePlanActive: (SubscriptionPlan) -> Unit,
    onUpdatePlanForm: ((PlanFormState) -> PlanFormState) -> Unit,
    onSubmitPlanForm: () -> Unit,
    onDismissPlanForm: () -> Unit,
    onSaveWarningConfig: (String, Boolean) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    var showConfigDialog by remember { mutableStateOf(false) }
    var pendingTogglePlan by remember { mutableStateOf<SubscriptionPlan?>(null) }

    if (planFormState.isOpen) {
        PlanEditorDialog(
            state = planFormState,
            onUpdate = onUpdatePlanForm,
            onSubmit = onSubmitPlanForm,
            onDismiss = onDismissPlanForm,
        )
    }

    if (showConfigDialog) {
        WarningConfigDialog(
            initialDaysCsv = config?.defaultWarningDays?.joinToString(", ").orEmpty(),
            initialAllowDuplicate = config?.allowDuplicateActiveDefault ?: false,
            onSave = { csv, allowDup ->
                showConfigDialog = false
                onSaveWarningConfig(csv, allowDup)
            },
            onDismiss = { showConfigDialog = false },
        )
    }

    pendingTogglePlan?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingTogglePlan = null },
            title = {
                Text(
                    stringResource(
                        if (target.active) R.string.sub_deactivate_plan_confirm_title else R.string.sub_activate_plan_confirm_title,
                    ),
                )
            },
            text = { Text(stringResource(R.string.sub_plan_status_confirm_desc, target.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingTogglePlan = null
                        onTogglePlanActive(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                ) {
                    Text(stringResource(R.string.hosp_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTogglePlan = null }) {
                    Text(stringResource(R.string.sa_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreatePlanClicked,
                containerColor = NavyPrimary,
                contentColor = PureWhite,
                modifier = Modifier.testTag("create_plan_fab"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.sub_create_plan_button))
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("subscription_plans_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(onClick = onBackClicked, modifier = Modifier.testTag("plans_back_button")) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.hosp_back_cd),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sub_plans_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.sub_plans_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { showConfigDialog = true },
                            modifier = Modifier.testTag("warning_config_button"),
                        ) {
                            Icon(
                                Icons.Outlined.NotificationsActive,
                                contentDescription = stringResource(R.string.sub_warning_config_title),
                                tint = NavyPrimary,
                            )
                        }
                    }
                }

                when (plansState) {
                    is UiState.Loading -> {
                        item {
                            FoundationCard {
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(stringResource(R.string.hosp_loading))
                                }
                            }
                        }
                    }
                    is UiState.Error -> {
                        item {
                            FoundationCard {
                                Text(
                                    text = plansState.message,
                                    color = StatusErrorFg,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }
                    is UiState.Success -> {
                        if (plansState.data.isEmpty()) {
                            item {
                                FoundationCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.WorkspacePremium,
                                            contentDescription = null,
                                            tint = NavyPrimary,
                                            modifier = Modifier.size(36.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.sub_plans_empty_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = stringResource(R.string.sub_plans_empty_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            items(plansState.data, key = { it.id }) { plan ->
                                PlanCard(
                                    plan = plan,
                                    isBusy = isBusy,
                                    onEdit = { onEditPlanClicked(plan) },
                                    onToggleActive = { pendingTogglePlan = plan },
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(64.dp)) }
            }
        }
    }
}

@Composable
private fun PlanCard(
    plan: SubscriptionPlan,
    isBusy: Boolean,
    onEdit: () -> Unit,
    onToggleActive: () -> Unit,
) {
    val (bg, fg) = planStatusColors(plan.parsedStatus())
    FoundationCard(modifier = Modifier.testTag("plan_card_${plan.planCode}")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(plan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        plan.planCode,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPillCustom(
                    label = plan.parsedStatus().label.uppercase(),
                    containerColor = bg,
                    contentColor = fg,
                )
            }
            if (plan.description.isNotBlank()) {
                Text(
                    text = plan.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            SubKeyValueRow(
                stringResource(R.string.sub_price_label),
                SubscriptionAccessPolicy.formatPaiseAsCurrency(plan.pricePaise, plan.currency),
            )
            SubKeyValueRow(
                stringResource(R.string.sub_duration_label),
                "${plan.durationValue} ${plan.parsedDurationUnit().label}",
            )
            SubKeyValueRow(
                stringResource(R.string.sub_limits_label),
                "${plan.maxEmployees} emp • ${plan.maxDepartments} dept • ${plan.maxHrUsers} HR",
            )
            SubKeyValueRow(
                stringResource(R.string.sub_trial_label),
                if (plan.trialAvailable) "${plan.trialDurationDays} days" else stringResource(R.string.sub_trial_disabled),
            )
            if (plan.features.isNotEmpty()) {
                SubKeyValueRow(
                    stringResource(R.string.sub_features_label),
                    plan.features.joinToString(", "),
                )
            }
            if (plan.expiryWarningDays.isNotEmpty()) {
                SubKeyValueRow(
                    stringResource(R.string.sub_warnings_label),
                    plan.expiryWarningDays.joinToString(", ") { "${it}d" },
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onEdit,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_plan_button_${plan.planCode}"),
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.hosp_edit_button))
                }
                OutlinedButton(
                    onClick = onToggleActive,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("toggle_plan_button_${plan.planCode}"),
                ) {
                    Text(
                        stringResource(
                            if (plan.active) R.string.hosp_deactivate_button else R.string.hosp_activate_button,
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanEditorDialog(
    state: PlanFormState,
    onUpdate: ((PlanFormState) -> PlanFormState) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (state.editingPlanId == null) R.string.sub_create_plan_title else R.string.sub_edit_plan_title,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.errorMessage?.let {
                    Text(it, color = StatusErrorFg, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = state.planCode,
                    onValueChange = { v -> onUpdate { it.copy(planCode = v.uppercase()) } },
                    label = { Text(stringResource(R.string.sub_plan_code_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plan_code_input"),
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = { v -> onUpdate { it.copy(name = v) } },
                    label = { Text(stringResource(R.string.sub_plan_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plan_name_input"),
                )
                OutlinedTextField(
                    value = state.description,
                    onValueChange = { v -> onUpdate { it.copy(description = v) } },
                    label = { Text(stringResource(R.string.sub_plan_desc_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("plan_desc_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.durationValueText,
                        onValueChange = { v -> onUpdate { it.copy(durationValueText = v.filter(Char::isDigit)) } },
                        label = { Text(stringResource(R.string.sub_duration_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("plan_duration_input"),
                    )
                    OutlinedTextField(
                        value = state.priceRupeesText,
                        onValueChange = { v -> onUpdate { it.copy(priceRupeesText = v) } },
                        label = { Text(stringResource(R.string.sub_price_inr_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("plan_price_input"),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanDurationUnit.entries.forEach { unit ->
                        FilterChip(
                            selected = state.durationUnit == unit,
                            onClick = { onUpdate { it.copy(durationUnit = unit) } },
                            label = { Text(unit.label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.maxEmployeesText,
                        onValueChange = { v -> onUpdate { it.copy(maxEmployeesText = v.filter(Char::isDigit)) } },
                        label = { Text(stringResource(R.string.sub_max_employees_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("plan_max_emp_input"),
                    )
                    OutlinedTextField(
                        value = state.maxDepartmentsText,
                        onValueChange = { v -> onUpdate { it.copy(maxDepartmentsText = v.filter(Char::isDigit)) } },
                        label = { Text(stringResource(R.string.sub_max_dept_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("plan_max_dept_input"),
                    )
                }
                OutlinedTextField(
                    value = state.maxHrUsersText,
                    onValueChange = { v -> onUpdate { it.copy(maxHrUsersText = v.filter(Char::isDigit)) } },
                    label = { Text(stringResource(R.string.sub_max_hr_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("plan_max_hr_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.sub_trial_available_label), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.trialAvailable,
                        onCheckedChange = { c -> onUpdate { it.copy(trialAvailable = c) } },
                        modifier = Modifier.testTag("plan_trial_switch"),
                    )
                }
                if (state.trialAvailable) {
                    OutlinedTextField(
                        value = state.trialDurationDaysText,
                        onValueChange = { v -> onUpdate { it.copy(trialDurationDaysText = v.filter(Char::isDigit)) } },
                        label = { Text(stringResource(R.string.sub_trial_days_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("plan_trial_days_input"),
                    )
                }
                OutlinedTextField(
                    value = state.featuresCsv,
                    onValueChange = { v -> onUpdate { it.copy(featuresCsv = v) } },
                    label = { Text(stringResource(R.string.sub_features_csv_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("plan_features_input"),
                )
                OutlinedTextField(
                    value = state.warningDaysCsv,
                    onValueChange = { v -> onUpdate { it.copy(warningDaysCsv = v) } },
                    label = { Text(stringResource(R.string.sub_warning_days_csv_label)) },
                    modifier = Modifier.fillMaxWidth().testTag("plan_warnings_input"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanStatus.entries.forEach { st ->
                        FilterChip(
                            selected = state.status == st,
                            onClick = { onUpdate { it.copy(status = st) } },
                            label = { Text(st.label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                modifier = Modifier.testTag("save_plan_button"),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PureWhite)
                } else {
                    Text(stringResource(R.string.hosp_save_changes_button))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.isSubmitting) {
                Text(stringResource(R.string.sa_cancel))
            }
        },
    )
}

@Composable
private fun WarningConfigDialog(
    initialDaysCsv: String,
    initialAllowDuplicate: Boolean,
    onSave: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var daysCsv by remember { mutableStateOf(initialDaysCsv) }
    var allowDup by remember { mutableStateOf(initialAllowDuplicate) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sub_warning_config_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.sub_warning_config_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = daysCsv,
                    onValueChange = { daysCsv = it },
                    label = { Text(stringResource(R.string.sub_warning_days_csv_label)) },
                    placeholder = { Text("30, 15, 7, 3, 1") },
                    modifier = Modifier.fillMaxWidth().testTag("warning_config_days_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.sub_allow_overlap_default_label),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = allowDup, onCheckedChange = { allowDup = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(daysCsv, allowDup) },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                modifier = Modifier.testTag("save_warning_config_button"),
            ) {
                Text(stringResource(R.string.hosp_save_changes_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sa_cancel))
            }
        },
    )
}
