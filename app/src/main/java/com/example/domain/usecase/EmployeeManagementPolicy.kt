package com.example.domain.usecase

import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeFormInput
import com.example.models.EmployeeGender
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.OrgSelectionValidationResult
import com.example.models.PhotoUploadStatus
import com.example.models.UserRole
import java.security.SecureRandom
import java.util.Locale

data class EmployeeValidationResult(
    val isValid: Boolean,
    val normalizedEmployeeCode: String = "",
    val normalizedMobile: String = "",
    val normalizedEmail: String = "",
    val employeeCodeError: String? = null,
    val fullNameError: String? = null,
    val mobileError: String? = null,
    val emailError: String? = null,
    val dateOfBirthError: String? = null,
    val genderError: String? = null,
    val addressError: String? = null,
    val departmentError: String? = null,
    val designationError: String? = null,
    val joiningDateError: String? = null,
    val salaryRefError: String? = null,
)

/**
 * Pure domain policy & validation engine for Phase 8 Employee Management & Duplicate Prevention.
 * Enforces dynamic Employee ID generation, mobile/email normalization, Phase 7 active org checks,
 * rehire verification rules, photo storage honesty, and strict RBAC.
 */
object EmployeeManagementPolicy {
    private val secureRandom = SecureRandom()
    private const val ALPHANUM = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val EMPLOYEE_ID_REGEX = Regex("^EMP-[A-Z0-9]{4,8}-[A-Z0-9]{5,8}$")

    /**
     * Generates a dynamic, Firestore-safe Employee ID matching `EMP-XXXXXX-XXXXXX`.
     */
    fun generateEmployeeId(hospitalId: String): String {
        val hTag = hospitalId
            .uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9]"), "")
            .takeLast(6)
            .padStart(6, 'X')
        val nonce = buildString(6) {
            repeat(6) { append(ALPHANUM[secureRandom.nextInt(ALPHANUM.length)]) }
        }
        return "EMP-$hTag-$nonce"
    }

    fun normalizeEmployeeCode(raw: String): String =
        AuthSecurityPolicy.normalizeUserId(raw)

    fun normalizeMobile(raw: String): String? =
        HrAccountPolicy.normalizeIndianMobile(raw)

    fun normalizeEmail(raw: String): String =
        HrAccountPolicy.normalizeEmail(raw)

    fun employeeIdIndexKey(rawCode: String): String =
        HrAccountPolicy.userIdIndexKey(normalizeEmployeeCode(rawCode))

    fun mobileIndexKey(normalizedMobile: String): String =
        HrAccountPolicy.mobileIndexKey(normalizedMobile)

    fun emailIndexKey(rawEmail: String): String =
        HrAccountPolicy.emailIndexKey(normalizeEmail(rawEmail))

    fun isValidEmployeeCode(raw: String): Boolean =
        EMPLOYEE_ID_REGEX.matches(normalizeEmployeeCode(raw))

    fun resolvePhotoUploadStatus(localPhotoUri: String?): PhotoUploadStatus =
        if (!localPhotoUri.isNullOrBlank()) PhotoUploadStatus.PENDING_STORAGE else PhotoUploadStatus.NONE

    fun validateInput(
        input: EmployeeFormInput,
        department: Department?,
        designation: Designation?,
        isEdit: Boolean = false,
        existingDepartmentId: String? = null,
        existingDesignationId: String? = null,
    ): EmployeeValidationResult {
        val normCode = normalizeEmployeeCode(input.employeeCode)
        val normMobile = normalizeMobile(input.mobile)
        val normEmail = normalizeEmail(input.email)

        val codeError = if (!isEdit && !isValidEmployeeCode(normCode)) {
            "Employee ID must match EMP-XXXXXX-XXXXXX format."
        } else null
        val nameError = if (input.fullName.trim().length !in 2..120) {
            "Enter a valid full name (2–120 characters)."
        } else null
        val mobileError = if (normMobile == null) {
            "Enter a valid 10-digit Indian mobile number (+91, 91, or leading 0 accepted)."
        } else null
        val emailError = if (!HrAccountPolicy.isValidEmail(normEmail)) {
            "Enter a valid email address."
        } else null
        val dobError = if (input.dateOfBirthIso.isNotBlank() && !HrAccountPolicy.isValidJoiningDateIso(input.dateOfBirthIso)) {
            "Enter a valid date of birth (YYYY-MM-DD)."
        } else null
        val genderError = if (input.gender.isNotBlank() && EmployeeGender.fromRaw(input.gender) == null) {
            "Select a valid gender option."
        } else null
        val addressError = if (input.address.trim().length > 300) {
            "Address cannot exceed 300 characters."
        } else null
        val joiningError = if (!HrAccountPolicy.isValidJoiningDateIso(input.joiningDateIso)) {
            "Enter a valid joining date (YYYY-MM-DD)."
        } else null
        val salaryRefError = if (input.salaryStructureRef.trim().length > 80) {
            "Salary structure reference cannot exceed 80 characters."
        } else null

        var deptError: String? = null
        var desigError: String? = null
        val keepingExistingAssignment = isEdit &&
            input.departmentId == existingDepartmentId &&
            input.designationId == existingDesignationId
        if (!keepingExistingAssignment) {
            when (val orgCheck = OrgManagementPolicy.validateEmployeeOrgSelection(input.hospitalId, department, designation)) {
                is OrgSelectionValidationResult.Valid -> Unit
                is OrgSelectionValidationResult.Invalid -> {
                    if (orgCheck.message.contains("department", ignoreCase = true) &&
                        !orgCheck.message.contains("chosen department", ignoreCase = true)
                    ) {
                        deptError = orgCheck.message
                    } else {
                        desigError = orgCheck.message
                    }
                }
            }
        } else if (input.departmentId.isBlank()) {
            deptError = "Please select a department."
        } else if (input.designationId.isBlank()) {
            desigError = "Please select a designation."
        }

        val isValid = listOf(
            codeError, nameError, mobileError, emailError, dobError,
            genderError, addressError, deptError, desigError, joiningError, salaryRefError,
        ).all { it == null }

        return EmployeeValidationResult(
            isValid = isValid,
            normalizedEmployeeCode = normCode,
            normalizedMobile = normMobile.orEmpty(),
            normalizedEmail = normEmail,
            employeeCodeError = codeError,
            fullNameError = nameError,
            mobileError = mobileError,
            emailError = emailError,
            dateOfBirthError = dobError,
            genderError = genderError,
            addressError = addressError,
            departmentError = deptError,
            designationError = desigError,
            joiningDateError = joiningError,
            salaryRefError = salaryRefError,
        )
    }

    /**
     * Strict RBAC check for Employee Management:
     * - Hospital Admin: full access inside their own hospital.
     * - Active HR: strictly when `employeeProfileMgmt` permission is enabled.
     * - Employee / inactive HR / cross-hospital callers: strictly denied.
     */
    fun canManageEmployees(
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
        permission = HrPermissionKey.EMPLOYEE_PROFILE_MGMT,
        hrAccountActive = hrAccountActive,
    )

    /**
     * Rehire eligibility strictly requires matching a verified unique identifier
     * (normalized mobile OR lowercase email) on an INACTIVE record — NEVER name alone.
     */
    fun isVerifiedRehireCandidate(
        existing: Employee,
        candidateMobileNormalized: String?,
        candidateEmailLower: String?,
    ): Boolean {
        if (existing.isRecordActive()) return false
        val empMobile = existing.mobileNormalized ?: existing.phone?.let { normalizeMobile(it) }
        val empEmail = existing.emailLower ?: existing.email?.let { normalizeEmail(it) }
        val mobileMatch = !candidateMobileNormalized.isNullOrBlank() && empMobile == candidateMobileNormalized
        val emailMatch = !candidateEmailLower.isNullOrBlank() && empEmail == candidateEmailLower
        return mobileMatch || emailMatch
    }

    fun buildRehireHistoryEntry(
        rejoinDateIso: String,
        departmentId: String,
        designationId: String,
        actorLabel: String,
        note: String,
    ): String {
        val cleanNote = note.trim().take(100)
        return buildString {
            append(rejoinDateIso.trim())
            append(": Rehired into ")
            append(departmentId)
            append("/")
            append(designationId)
            append(" by ")
            append(actorLabel.take(40))
            if (cleanNote.isNotEmpty()) {
                append(" — ")
                append(cleanNote)
            }
        }.take(220)
    }
}
