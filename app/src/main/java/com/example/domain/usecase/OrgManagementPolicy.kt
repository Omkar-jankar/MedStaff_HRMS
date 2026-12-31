package com.example.domain.usecase

import com.example.models.Department
import com.example.models.DepartmentFormInput
import com.example.models.Designation
import com.example.models.DesignationFormInput
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.OrgSelectionValidationResult
import com.example.models.UserRole
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

data class OrgFormValidationResult(
    val isValid: Boolean,
    val normalizedName: String = "",
    val normalizedCode: String = "",
    val nameError: String? = null,
    val codeError: String? = null,
    val departmentError: String? = null,
    val descriptionError: String? = null,
    val gradeLevelError: String? = null,
)

/**
 * Pure domain policy & validation engine for Phase 7 Department & Designation Management.
 * Enforces multi-tenant isolation, normalized uniqueness keys, HR permission gating,
 * deactivation safety rules, and Phase 8 Employee profile selection validation.
 */
object OrgManagementPolicy {
    private val secureRandom = SecureRandom()
    private const val ALPHANUM = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val CODE_REGEX = Regex("^[A-Z0-9][A-Z0-9_-]{1,23}$")

    fun generateDepartmentId(hospitalId: String): String =
        generateOrgId(prefix = "DEPT", hospitalId = hospitalId)

    fun generateDesignationId(hospitalId: String): String =
        generateOrgId(prefix = "DESG", hospitalId = hospitalId)

    private fun generateOrgId(prefix: String, hospitalId: String): String {
        val hTag = hospitalId
            .uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9]"), "")
            .takeLast(4)
            .padStart(4, 'X')
        val nonce = buildString(6) {
            repeat(6) { append(ALPHANUM[secureRandom.nextInt(ALPHANUM.length)]) }
        }
        return "${prefix}_${hTag}_$nonce"
    }

    fun normalizeName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun normalizeCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), "_")

    fun departmentNameIndexKey(normalizedName: String): String = sha256Short("dn:$normalizedName")
    fun departmentCodeIndexKey(normalizedCode: String): String = sha256Short("dc:$normalizedCode")
    fun designationNameIndexKey(departmentId: String, normalizedName: String): String =
        sha256Short("sgn:$departmentId:$normalizedName")
    fun designationCodeIndexKey(departmentId: String, normalizedCode: String): String =
        sha256Short("sgc:$departmentId:$normalizedCode")

    private fun sha256Short(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun validateDepartmentInput(input: DepartmentFormInput): OrgFormValidationResult {
        val trimmedName = input.name.trim().replace(Regex("\\s+"), " ")
        val normName = normalizeName(input.name)
        val normCode = normalizeCode(input.code)
        val nameError = when {
            trimmedName.length < 2 -> "Department name must be at least 2 characters."
            trimmedName.length > 100 -> "Department name cannot exceed 100 characters."
            else -> null
        }
        val codeError = when {
            normCode.length < 2 -> "Department code must be at least 2 characters."
            normCode.length > 24 -> "Department code cannot exceed 24 characters."
            !CODE_REGEX.matches(normCode) -> "Use letters, digits, hyphens, or underscores only."
            else -> null
        }
        val descError = if (input.description.trim().length > 300) {
            "Description cannot exceed 300 characters."
        } else null
        return OrgFormValidationResult(
            isValid = nameError == null && codeError == null && descError == null,
            normalizedName = normName,
            normalizedCode = normCode,
            nameError = nameError,
            codeError = codeError,
            descriptionError = descError,
        )
    }

    fun validateDesignationInput(input: DesignationFormInput): OrgFormValidationResult {
        val trimmedName = input.name.trim().replace(Regex("\\s+"), " ")
        val normName = normalizeName(input.name)
        val normCode = normalizeCode(input.code)
        val deptError = if (input.departmentId.isBlank()) {
            "Select an active department."
        } else null
        val nameError = when {
            trimmedName.length < 2 -> "Designation name must be at least 2 characters."
            trimmedName.length > 100 -> "Designation name cannot exceed 100 characters."
            else -> null
        }
        val codeError = when {
            normCode.length < 2 -> "Designation code must be at least 2 characters."
            normCode.length > 24 -> "Designation code cannot exceed 24 characters."
            !CODE_REGEX.matches(normCode) -> "Use letters, digits, hyphens, or underscores only."
            else -> null
        }
        val descError = if (input.description.trim().length > 300) {
            "Description cannot exceed 300 characters."
        } else null
        val gradeError = if (input.gradeLevel !in 1L..20L) {
            "Grade level must be between 1 and 20."
        } else null
        return OrgFormValidationResult(
            isValid = deptError == null && nameError == null && codeError == null &&
                descError == null && gradeError == null,
            normalizedName = normName,
            normalizedCode = normCode,
            nameError = nameError,
            codeError = codeError,
            departmentError = deptError,
            descriptionError = descError,
            gradeLevelError = gradeError,
        )
    }

    fun canManageDepartments(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        hrPermissions: HrPermissions? = null,
        hrAccountActive: Boolean = false,
    ): Boolean = HrAccountPolicy.hasOperationalPermission(
        callerRole = callerRole,
        callerHospitalId = callerHospitalId,
        targetHospitalId = targetHospitalId,
        hrPermissions = hrPermissions,
        permission = HrPermissionKey.DEPARTMENT_MANAGEMENT,
        hrAccountActive = hrAccountActive,
    )

    fun canManageDesignations(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        hrPermissions: HrPermissions? = null,
        hrAccountActive: Boolean = false,
    ): Boolean = HrAccountPolicy.hasOperationalPermission(
        callerRole = callerRole,
        callerHospitalId = callerHospitalId,
        targetHospitalId = targetHospitalId,
        hrPermissions = hrPermissions,
        permission = HrPermissionKey.DESIGNATION_MANAGEMENT,
        hrAccountActive = hrAccountActive,
    )

    fun buildDepartmentDeactivationWarning(
        departmentName: String,
        linkedEmployeeCount: Int,
        linkedDesignationCount: Int,
    ): String {
        val parts = mutableListOf<String>()
        if (linkedEmployeeCount > 0) parts.add("$linkedEmployeeCount employee(s)")
        if (linkedDesignationCount > 0) parts.add("$linkedDesignationCount designation(s)")
        return if (parts.isEmpty()) {
            "Deactivating \"$departmentName\" prevents assigning new employees or creating new designations under it. Existing history is preserved."
        } else {
            "Warning: \"$departmentName\" is linked to ${parts.joinToString(" and ")}. They will NOT be deleted or reassigned, but new employees and new designations cannot use this department until reactivated."
        }
    }

    fun buildDesignationDeactivationWarning(
        designationTitle: String,
        linkedEmployeeCount: Int,
    ): String = if (linkedEmployeeCount > 0) {
        "Warning: \"$designationTitle\" is assigned to $linkedEmployeeCount employee(s). Existing records will NOT be deleted or reassigned, but new employees cannot be assigned this designation until reactivated."
    } else {
        "Deactivating \"$designationTitle\" prevents assigning it to new employees. Historical records are preserved."
    }

    /**
     * Reusable validation for Phase 8 Employee Profile integration:
     * - Both records must belong to the same hospital.
     * - Both records must be ACTIVE for new assignments.
     * - Designation must belong to the selected Department.
     */
    fun validateEmployeeOrgSelection(
        hospitalId: String,
        department: Department?,
        designation: Designation?,
    ): OrgSelectionValidationResult {
        if (hospitalId.isBlank()) {
            return OrgSelectionValidationResult.Invalid("Hospital context is missing.")
        }
        if (department == null) {
            return OrgSelectionValidationResult.Invalid("Please select a department.")
        }
        if (department.hospitalId != hospitalId) {
            return OrgSelectionValidationResult.Invalid("Selected department does not belong to this hospital.")
        }
        if (!department.isActive()) {
            return OrgSelectionValidationResult.Invalid("Inactive department cannot be assigned to new employees.")
        }
        if (designation == null) {
            return OrgSelectionValidationResult.Invalid("Please select a designation.")
        }
        if (designation.hospitalId != hospitalId) {
            return OrgSelectionValidationResult.Invalid("Selected designation does not belong to this hospital.")
        }
        if (designation.departmentId != department.id) {
            return OrgSelectionValidationResult.Invalid("Selected designation does not belong to the chosen department.")
        }
        if (!designation.isActive()) {
            return OrgSelectionValidationResult.Invalid("Inactive designation cannot be assigned to new employees.")
        }
        return OrgSelectionValidationResult.Valid(
            departmentId = department.id,
            departmentName = department.name,
            designationId = designation.id,
            designationTitle = designation.title,
        )
    }
}
