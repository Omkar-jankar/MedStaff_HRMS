package com.example.domain.validation

import com.example.utils.IdGenerator

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val reason: String) : ValidationResult
}

object TenantValidation {
    fun validateHospitalId(hospitalId: String): ValidationResult =
        when {
            hospitalId.isBlank() -> ValidationResult.Invalid("hospitalId is required")
            !IdGenerator.isSafeFirestoreId(hospitalId) ->
                ValidationResult.Invalid("hospitalId must match ^[a-zA-Z0-9_-]{1,128}$")
            else -> ValidationResult.Valid
        }

    fun validateBoundedText(
        value: String,
        fieldName: String,
        minLen: Int,
        maxLen: Int,
    ): ValidationResult =
        when {
            value.trim().length < minLen ->
                ValidationResult.Invalid("$fieldName must be at least $minLen characters")
            value.trim().length > maxLen ->
                ValidationResult.Invalid("$fieldName must not exceed $maxLen characters")
            else -> ValidationResult.Valid
        }

    fun validatePayrollMath(
        basicPayPaise: Long,
        allowancesPaise: Long,
        deductionsPaise: Long,
        netPayPaise: Long,
    ): ValidationResult =
        when {
            basicPayPaise < 0L || allowancesPaise < 0L || deductionsPaise < 0L ->
                ValidationResult.Invalid("Payroll components cannot be negative")
            netPayPaise != (basicPayPaise + allowancesPaise - deductionsPaise) ->
                ValidationResult.Invalid("netPayPaise must equal basic + allowances - deductions")
            netPayPaise < 0L ->
                ValidationResult.Invalid("netPayPaise cannot be negative")
            else -> ValidationResult.Valid
        }
}
