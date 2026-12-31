package com.example.models

import androidx.annotation.Keep

@Keep
enum class EmployeeGender(val label: String) {
    MALE("Male"),
    FEMALE("Female"),
    OTHER("Other"),
    PREFER_NOT_TO_SAY("Prefer not to say");

    companion object {
        fun fromRaw(raw: String?): EmployeeGender? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

@Keep
enum class EmploymentType(val label: String) {
    PERMANENT("Permanent"),
    CONTRACT("Contract");

    companion object {
        fun fromRaw(raw: String?): EmploymentType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PERMANENT
    }
}

@Keep
enum class PhotoUploadStatus(val label: String) {
    NONE("No photo"),
    PENDING_STORAGE("Pending Storage");

    companion object {
        fun fromRaw(raw: String?): PhotoUploadStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

enum class EmployeeFilter {
    ALL,
    ACTIVE,
    INACTIVE,
    PENDING_BACKEND,
}

enum class EmployeeDuplicateReason {
    EMPLOYEE_ID,
    MOBILE,
    EMAIL,
    ADMIN_EMAIL,
    ADMIN_USER_ID,
}

data class EmployeeFormInput(
    val hospitalId: String,
    val employeeCode: String,
    val fullName: String,
    val mobile: String,
    val email: String,
    val dateOfBirthIso: String = "",
    val gender: String = "",
    val address: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val joiningDateIso: String = "",
    val employmentType: EmploymentType = EmploymentType.PERMANENT,
    val profilePhotoLocalUri: String? = null,
    val salaryStructureRef: String = "",
    val active: Boolean = true,
)

data class EmployeeRehireInput(
    val rejoinDateIso: String,
    val departmentId: String,
    val designationId: String,
    val employmentType: EmploymentType = EmploymentType.PERMANENT,
    val salaryStructureRef: String = "",
    val note: String = "",
)

data class EmployeeDuplicateMatch(
    val reason: EmployeeDuplicateReason,
    val matchedValue: String,
    val message: String,
    val rehireCandidate: Employee? = null,
)

sealed interface EmployeeCreateOutcome {
    data class CreatedPendingBackend(
        val employee: Employee,
        val message: String,
    ) : EmployeeCreateOutcome

    data class DuplicateFound(
        val match: EmployeeDuplicateMatch,
    ) : EmployeeCreateOutcome
}

sealed interface EmployeeProvisionResult {
    data class Provisioned(
        val employeeId: String,
        val authUid: String,
        val employeeCode: String,
        val status: String,
        val temporaryPassword: String?,
        val mustChangePassword: Boolean,
        val message: String,
    ) : EmployeeProvisionResult

    data class BackendNotConfigured(val message: String) : EmployeeProvisionResult
    data class Duplicate(val field: String, val message: String) : EmployeeProvisionResult
    data class Forbidden(val message: String) : EmployeeProvisionResult
    data class Error(val message: String) : EmployeeProvisionResult
}
