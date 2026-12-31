package com.example.models

import androidx.annotation.Keep

@Keep
enum class OrgStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String?, activeFallback: Boolean = true): OrgStatus = when {
            raw.equals(ACTIVE.name, ignoreCase = true) -> ACTIVE
            raw.equals(INACTIVE.name, ignoreCase = true) -> INACTIVE
            else -> if (activeFallback) ACTIVE else INACTIVE
        }
    }
}

enum class OrgFilter {
    ALL,
    ACTIVE,
    INACTIVE,
}

data class DepartmentFormInput(
    val hospitalId: String,
    val name: String,
    val code: String,
    val description: String = "",
    val headEmployeeId: String = "",
    val active: Boolean = true,
)

data class DesignationFormInput(
    val hospitalId: String,
    val departmentId: String,
    val name: String,
    val code: String,
    val description: String = "",
    val gradeLevel: Long = 1L,
    val active: Boolean = true,
)

data class DepartmentEmployeeCount(
    val departmentId: String,
    val departmentName: String,
    val departmentCode: String,
    val active: Boolean,
    val employeeCount: Int,
    val designationCount: Int,
)

data class OrgDashboardMetrics(
    val totalDepartments: Int = 0,
    val activeDepartments: Int = 0,
    val inactiveDepartments: Int = 0,
    val totalDesignations: Int = 0,
    val activeDesignations: Int = 0,
    val inactiveDesignations: Int = 0,
    val departmentEmployeeCounts: List<DepartmentEmployeeCount> = emptyList(),
    val designationEmployeeCounts: Map<String, Int> = emptyMap(),
)

sealed interface OrgSelectionValidationResult {
    data class Valid(
        val departmentId: String,
        val departmentName: String,
        val designationId: String,
        val designationTitle: String,
    ) : OrgSelectionValidationResult

    data class Invalid(val message: String) : OrgSelectionValidationResult
}
