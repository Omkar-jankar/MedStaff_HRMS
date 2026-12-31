package com.example.domain.usecase

import com.example.models.CreateHrAccountInput
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.UpdateHrAccountInput
import com.example.models.UserRole
import com.example.utils.HospitalIdGenerator
import java.security.SecureRandom
import java.util.Locale

data class HrValidationResult(
    val isValid: Boolean,
    val normalizedUserId: String = "",
    val normalizedMobile: String = "",
    val normalizedEmail: String = "",
    val fullNameError: String? = null,
    val mobileError: String? = null,
    val emailError: String? = null,
    val joiningDateError: String? = null,
    val userIdError: String? = null,
)

/**
 * Centralized Phase 6 policy & validation engine for HR accounts, global uniqueness keys,
 * Indian mobile normalization, and strict RBAC / least-privilege permission enforcement.
 */
object HrAccountPolicy {
    private val secureRandom = SecureRandom()
    private const val ALPHANUM = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,12}$")
    private val INDIAN_MOBILE_DIGITS_REGEX = Regex("^[6-9][0-9]{9}$")
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val HR_USER_ID_REGEX = Regex("^HR-[A-Z0-9]{4,10}-[A-Z0-9]{4,6}$")

    /**
     * Generates a dynamic, Firestore-safe HR User ID matching `HR-XXXXXX-XXXX`.
     */
    fun generateHrUserId(hospitalId: String): String {
        val suffix = hospitalId
            .uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9]"), "")
            .takeLast(6)
            .padStart(6, 'X')
        val nonce = buildString(4) {
            repeat(4) { append(ALPHANUM[secureRandom.nextInt(ALPHANUM.length)]) }
        }
        return "HR-$suffix-$nonce"
    }

    /**
     * Normalizes Indian mobile numbers (10 digits, 0-prefix, 91-prefix, +91 with spaces/dashes)
     * into canonical E.164 format `+91XXXXXXXXXX`. Returns null if invalid.
     */
    fun normalizeIndianMobile(raw: String): String? {
        val digitsOnly = raw.trim().replace(Regex("[^0-9]"), "")
        val localTen = when {
            digitsOnly.length == 10 -> digitsOnly
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> digitsOnly.substring(1)
            digitsOnly.length == 12 && digitsOnly.startsWith("91") -> digitsOnly.substring(2)
            digitsOnly.length == 14 && digitsOnly.startsWith("0091") -> digitsOnly.substring(4)
            else -> return null
        }
        return if (INDIAN_MOBILE_DIGITS_REGEX.matches(localTen)) "+91$localTen" else null
    }

    fun normalizeEmail(raw: String): String = raw.trim().lowercase(Locale.ROOT)

    fun isValidEmail(raw: String): Boolean {
        val email = normalizeEmail(raw)
        return email.length in 5..180 && EMAIL_REGEX.matches(email)
    }

    fun isValidJoiningDateIso(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!ISO_DATE_REGEX.matches(trimmed)) return false
        val parts = trimmed.split("-")
        val year = parts[0].toIntOrNull() ?: return false
        val month = parts[1].toIntOrNull() ?: return false
        val day = parts[2].toIntOrNull() ?: return false
        if (year !in 1950..2100 || month !in 1..12 || day !in 1..31) return false
        val maxDay = when (month) {
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return day <= maxDay
    }

    fun isValidHrUserId(raw: String): Boolean =
        HR_USER_ID_REGEX.matches(AuthSecurityPolicy.normalizeUserId(raw))

    fun userIdIndexKey(rawUserId: String): String =
        HospitalIdGenerator.normalizeIndexKey(AuthSecurityPolicy.normalizeUserId(rawUserId))

    fun mobileIndexKey(normalizedMobile: String): String {
        val digits = normalizedMobile.replace(Regex("[^0-9]"), "")
        return "in_$digits"
    }

    fun emailIndexKey(rawEmail: String): String =
        HospitalIdGenerator.normalizeIndexKey(normalizeEmail(rawEmail))

    fun validateCreateInput(input: CreateHrAccountInput): HrValidationResult {
        val normalizedUserId = AuthSecurityPolicy.normalizeUserId(input.hrUserId)
        val normalizedEmail = normalizeEmail(input.email)
        val normalizedMobile = normalizeIndianMobile(input.mobile)
        val fullNameError = if (input.fullName.trim().length < 2 || input.fullName.trim().length > 120) {
            "Enter a valid full name (2–120 characters)."
        } else null
        val mobileError = if (normalizedMobile == null) {
            "Enter a valid 10-digit Indian mobile number."
        } else null
        val emailError = if (!isValidEmail(normalizedEmail)) {
            "Enter a valid email address."
        } else null
        val joiningDateError = if (!isValidJoiningDateIso(input.joiningDateIso)) {
            "Enter a valid joining date (YYYY-MM-DD)."
        } else null
        val userIdError = if (!isValidHrUserId(normalizedUserId)) {
            "HR User ID must match HR-XXXXXX-XXXX format."
        } else null

        val isValid = fullNameError == null &&
            mobileError == null &&
            emailError == null &&
            joiningDateError == null &&
            userIdError == null

        return HrValidationResult(
            isValid = isValid,
            normalizedUserId = normalizedUserId,
            normalizedMobile = normalizedMobile.orEmpty(),
            normalizedEmail = normalizedEmail,
            fullNameError = fullNameError,
            mobileError = mobileError,
            emailError = emailError,
            joiningDateError = joiningDateError,
            userIdError = userIdError,
        )
    }

    fun validateUpdateInput(input: UpdateHrAccountInput): HrValidationResult {
        val normalizedEmail = normalizeEmail(input.email)
        val normalizedMobile = normalizeIndianMobile(input.mobile)
        val fullNameError = if (input.fullName.trim().length < 2 || input.fullName.trim().length > 120) {
            "Enter a valid full name (2–120 characters)."
        } else null
        val mobileError = if (normalizedMobile == null) {
            "Enter a valid 10-digit Indian mobile number."
        } else null
        val emailError = if (!isValidEmail(normalizedEmail)) {
            "Enter a valid email address."
        } else null
        val joiningDateError = if (!isValidJoiningDateIso(input.joiningDateIso)) {
            "Enter a valid joining date (YYYY-MM-DD)."
        } else null

        val isValid = fullNameError == null &&
            mobileError == null &&
            emailError == null &&
            joiningDateError == null

        return HrValidationResult(
            isValid = isValid,
            normalizedMobile = normalizedMobile.orEmpty(),
            normalizedEmail = normalizedEmail,
            fullNameError = fullNameError,
            mobileError = mobileError,
            emailError = emailError,
            joiningDateError = joiningDateError,
        )
    }

    // -------------------------------------------------------------------------
    // Strict RBAC & Permission Guards (enforced in repositories & backend)
    // -------------------------------------------------------------------------

    fun canCreateHrAccount(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        superAdminOverrideAuthorized: Boolean = false,
    ): Boolean {
        if (targetHospitalId.isBlank()) return false
        return when (callerRole) {
            UserRole.HOSPITAL_ADMIN -> !callerHospitalId.isNullOrBlank() && callerHospitalId == targetHospitalId
            UserRole.SUPER_ADMIN -> superAdminOverrideAuthorized
            UserRole.HR_MANAGER, UserRole.EMPLOYEE -> false
        }
    }

    fun canManageHrAccount(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
    ): Boolean =
        callerRole == UserRole.HOSPITAL_ADMIN &&
            !callerHospitalId.isNullOrBlank() &&
            callerHospitalId == targetHospitalId

    fun canModifyHrPermissions(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
    ): Boolean = canManageHrAccount(callerRole, callerHospitalId, targetHospitalId)

    /**
     * Checks operational HRMS module access.
     * - Hospital Admin has full operational access inside their own hospital.
     * - Active HR has access strictly when the specific permission key is enabled.
     * - Inactive/deactivated HR immediately loses all operational access.
     * - Employees and cross-hospital callers are denied.
     */
    fun hasOperationalPermission(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        hrPermissions: HrPermissions?,
        permission: HrPermissionKey,
        hrAccountActive: Boolean = false,
    ): Boolean {
        if (targetHospitalId.isBlank()) return false
        if (callerHospitalId.isNullOrBlank() || callerHospitalId != targetHospitalId) return false
        return when (callerRole) {
            UserRole.HOSPITAL_ADMIN -> true
            UserRole.HR_MANAGER -> hrAccountActive && hrPermissions?.hasPermission(permission) == true
            UserRole.SUPER_ADMIN, UserRole.EMPLOYEE -> false
        }
    }

    fun summarizePermissionChanges(previous: HrPermissions, updated: HrPermissions): String {
        val changes = HrPermissionKey.entries.mapNotNull { perm ->
            val oldVal = previous.hasPermission(perm)
            val newVal = updated.hasPermission(perm)
            if (oldVal != newVal) "${perm.key}:${if (newVal) "ON" else "OFF"}" else null
        }
        return if (changes.isEmpty()) "No permission changes" else changes.joinToString(", ")
    }
}
