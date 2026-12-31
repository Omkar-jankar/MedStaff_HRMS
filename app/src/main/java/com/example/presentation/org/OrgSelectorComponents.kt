package com.example.presentation.org

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.models.Department
import com.example.models.Designation

/**
 * Reusable Phase 7 selector displaying ONLY ACTIVE departments.
 * Stores/emits the department ID as reference while showing the human-readable name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DepartmentDropdownSelector(
    departments: List<Department>,
    selectedDepartmentId: String,
    onDepartmentSelected: (Department) -> Unit,
    label: String = stringResource(R.string.org_select_department),
    errorText: String? = null,
    enabled: Boolean = true,
    includeInactiveSelectedFallback: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val activeOptions = remember(departments, selectedDepartmentId, includeInactiveSelectedFallback) {
        val activeOnly = departments.filter { it.isActive() }
        if (includeInactiveSelectedFallback && selectedDepartmentId.isNotBlank() &&
            activeOnly.none { it.id == selectedDepartmentId }
        ) {
            val current = departments.firstOrNull { it.id == selectedDepartmentId }
            if (current != null) listOf(current) + activeOnly else activeOnly
        } else {
            activeOnly
        }
    }
    var expanded by remember { mutableStateOf(false) }
    val selected = activeOptions.firstOrNull { it.id == selectedDepartmentId }
        ?: departments.firstOrNull { it.id == selectedDepartmentId }
    val displayText = selected?.let {
        if (it.isActive()) "${it.name} (${it.code})" else "${it.name} (${it.code}) - INACTIVE"
    }.orEmpty()

    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = displayText,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            placeholder = {
                Text(
                    if (activeOptions.isEmpty()) stringResource(R.string.org_no_active_departments)
                    else stringResource(R.string.org_select_department_hint),
                )
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled) },
            isError = !errorText.isNullOrBlank(),
            supportingText = errorText?.let { { Text(it) } },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .testTag("org_department_selector"),
        )
        ExposedDropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false },
        ) {
            if (activeOptions.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.org_no_active_departments),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { expanded = false },
                    enabled = false,
                )
            } else {
                activeOptions.forEach { dept ->
                    DropdownMenuItem(
                        text = { Text("${dept.name} (${dept.code})") },
                        onClick = {
                            expanded = false
                            onDepartmentSelected(dept)
                        },
                        modifier = Modifier.testTag("org_department_option_${dept.id}"),
                    )
                }
            }
        }
    }
}

/**
 * Reusable Phase 7 selector displaying ONLY ACTIVE designations belonging to [selectedDepartmentId].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignationDropdownSelector(
    designations: List<Designation>,
    selectedDepartmentId: String,
    selectedDesignationId: String,
    onDesignationSelected: (Designation) -> Unit,
    label: String = stringResource(R.string.org_select_designation),
    errorText: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val activeOptions = remember(designations, selectedDepartmentId) {
        if (selectedDepartmentId.isBlank()) emptyList()
        else designations.filter { it.departmentId == selectedDepartmentId && it.isActive() }
    }
    var expanded by remember { mutableStateOf(false) }
    val selected = activeOptions.firstOrNull { it.id == selectedDesignationId }
    val displayText = selected?.let { "${it.title} (${it.code})" }.orEmpty()
    val canExpand = enabled && selectedDepartmentId.isNotBlank()

    ExposedDropdownMenuBox(
        expanded = expanded && canExpand,
        onExpandedChange = { if (canExpand) expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = displayText,
            onValueChange = {},
            readOnly = true,
            enabled = canExpand,
            label = { Text(label) },
            placeholder = {
                Text(
                    when {
                        selectedDepartmentId.isBlank() -> stringResource(R.string.org_select_dept_first)
                        activeOptions.isEmpty() -> stringResource(R.string.org_no_active_designations)
                        else -> stringResource(R.string.org_select_designation_hint)
                    },
                )
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && canExpand) },
            isError = !errorText.isNullOrBlank(),
            supportingText = errorText?.let { { Text(it) } },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .testTag("org_designation_selector"),
        )
        ExposedDropdownMenu(
            expanded = expanded && canExpand,
            onDismissRequest = { expanded = false },
        ) {
            if (activeOptions.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.org_no_active_designations),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { expanded = false },
                    enabled = false,
                )
            } else {
                activeOptions.forEach { desig ->
                    DropdownMenuItem(
                        text = { Text("${desig.title} (${desig.code})") },
                        onClick = {
                            expanded = false
                            onDesignationSelected(desig)
                        },
                        modifier = Modifier.testTag("org_designation_option_${desig.id}"),
                    )
                }
            }
        }
    }
}

/**
 * Composite Phase 8-ready field group for Employee Profile assignment.
 * Automatically clears the designation when the department changes so cross-department
 * mismatches are prevented in the UI before domain/repository validation runs.
 */
@Composable
fun OrgSelectionFieldGroup(
    departments: List<Department>,
    designations: List<Designation>,
    selectedDepartmentId: String,
    selectedDesignationId: String,
    onSelectionChanged: (departmentId: String, designationId: String) -> Unit,
    departmentError: String? = null,
    designationError: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DepartmentDropdownSelector(
            departments = departments,
            selectedDepartmentId = selectedDepartmentId,
            onDepartmentSelected = { dept ->
                val keepDesig = designations.any {
                    it.id == selectedDesignationId && it.departmentId == dept.id && it.isActive()
                }
                onSelectionChanged(dept.id, if (keepDesig) selectedDesignationId else "")
            },
            errorText = departmentError,
            enabled = enabled,
        )
        DesignationDropdownSelector(
            designations = designations,
            selectedDepartmentId = selectedDepartmentId,
            selectedDesignationId = selectedDesignationId,
            onDesignationSelected = { desig ->
                onSelectionChanged(selectedDepartmentId, desig.id)
            },
            errorText = designationError,
            enabled = enabled,
        )
    }
}
