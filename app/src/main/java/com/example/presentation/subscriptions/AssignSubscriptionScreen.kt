package com.example.presentation.subscriptions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UiState
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.SubscriptionPlan
import com.example.models.SubscriptionStatus
import com.example.presentation.components.FoundationCard
import com.example.presentation.components.SectionHeader
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.StatusErrorFg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssignSubscriptionScreen(
    formState: AssignSubscriptionFormState,
    plansState: UiState<List<SubscriptionPlan>>,
    onSelectPlan: (SubscriptionPlan) -> Unit,
    onUpdateForm: ((AssignSubscriptionFormState) -> AssignSubscriptionFormState) -> Unit,
    onOpenCreatePlans: () -> Unit,
    onSubmit: (List<SubscriptionPlan>) -> Unit,
    onBackClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackClicked)

    val activePlans = (plansState as? UiState.Success)?.data?.filter { it.active }.orEmpty()
    val selectedPlan = activePlans.firstOrNull { it.id == formState.selectedPlanId }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("assign_subscription_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onBackClicked, modifier = Modifier.testTag("assign_sub_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.hosp_back_cd),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sub_assign_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${formState.hospitalName} (${formState.hospitalId})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            formState.errorMessage?.let { err ->
                item {
                    FoundationCard {
                        Text(
                            text = err,
                            color = StatusErrorFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp).testTag("assign_sub_error"),
                        )
                    }
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_select_plan_section)) }

            item {
                when (plansState) {
                    is UiState.Loading -> {
                        FoundationCard {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(stringResource(R.string.hosp_loading))
                            }
                        }
                    }
                    is UiState.Error -> {
                        FoundationCard {
                            Text(plansState.message, color = StatusErrorFg, modifier = Modifier.padding(16.dp))
                        }
                    }
                    is UiState.Success -> {
                        if (activePlans.isEmpty()) {
                            FoundationCard {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.sub_no_active_plans),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    OutlinedButton(
                                        onClick = onOpenCreatePlans,
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                    ) {
                                        Text(stringResource(R.string.sub_manage_plans_button))
                                    }
                                }
                            }
                        } else {
                            FoundationCard {
                                Column {
                                    activePlans.forEach { plan ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectPlan(plan) }
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                                .testTag("select_plan_row_${plan.planCode}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            RadioButton(
                                                selected = formState.selectedPlanId == plan.id,
                                                onClick = { onSelectPlan(plan) },
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(plan.name, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    text = "${SubscriptionAccessPolicy.formatPaiseAsCurrency(plan.pricePaise, plan.currency)} • ${plan.durationValue} ${plan.parsedDurationUnit().label} • Max ${plan.maxEmployees} emp",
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
                }
            }

            item { SectionHeader(title = stringResource(R.string.sub_schedule_section)) }

            item {
                FoundationCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = formState.startDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(startDateIso = v) } },
                            label = { Text(stringResource(R.string.sub_start_date_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("assign_start_date_input"),
                        )
                        OutlinedTextField(
                            value = formState.expiryDateIso,
                            onValueChange = { v -> onUpdateForm { it.copy(expiryDateIso = v) } },
                            label = { Text(stringResource(R.string.sub_expiry_date_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("assign_expiry_date_input"),
                        )
                        if (selectedPlan?.trialAvailable == true) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.sub_enable_trial_label))
                                Switch(
                                    checked = formState.enableTrial,
                                    onCheckedChange = { c -> onUpdateForm { it.copy(enableTrial = c) } },
                                    modifier = Modifier.testTag("assign_trial_switch"),
                                )
                            }
                            if (formState.enableTrial) {
                                OutlinedTextField(
                                    value = formState.trialEndDateIso,
                                    onValueChange = { v -> onUpdateForm { it.copy(trialEndDateIso = v) } },
                                    label = { Text(stringResource(R.string.sub_trial_end_date_label)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("assign_trial_end_input"),
                                )
                            }
                        }
                        if (!formState.enableTrial) {
                            Text(
                                stringResource(R.string.sub_initial_status_label),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.PENDING).forEach { st ->
                                    FilterChip(
                                        selected = formState.initialStatus == st,
                                        onClick = { onUpdateForm { it.copy(initialStatus = st) } },
                                        label = { Text(st.label) },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = formState.warningDaysCsv,
                            onValueChange = { v -> onUpdateForm { it.copy(warningDaysCsv = v) } },
                            label = { Text(stringResource(R.string.sub_warning_days_csv_label)) },
                            modifier = Modifier.fillMaxWidth().testTag("assign_warnings_input"),
                        )
                        OutlinedTextField(
                            value = formState.internalNotes,
                            onValueChange = { v -> onUpdateForm { it.copy(internalNotes = v) } },
                            label = { Text(stringResource(R.string.sub_internal_notes_label)) },
                            modifier = Modifier.fillMaxWidth().testTag("assign_notes_input"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.sub_allow_overlap_label),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = formState.allowOverlapOverride,
                                onCheckedChange = { c -> onUpdateForm { it.copy(allowOverlapOverride = c) } },
                                modifier = Modifier.testTag("assign_overlap_switch"),
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { onSubmit(activePlans) },
                    enabled = !formState.isSubmitting && activePlans.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("submit_assign_subscription_button"),
                ) {
                    if (formState.isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PureWhite)
                    } else {
                        Text(stringResource(R.string.sub_assign_submit_button))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
