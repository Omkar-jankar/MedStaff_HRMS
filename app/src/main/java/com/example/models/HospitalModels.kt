package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class HospitalType(val label: String) {
    GOVERNMENT("Government"),
    PRIVATE("Private"),
    TRUST("Trust"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): HospitalType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PRIVATE
    }
}

@Keep
enum class HospitalStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive"),
    SUSPENDED("Suspended");

    companion object {
        fun fromRaw(raw: String?, activeFallback: Boolean = true): HospitalStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (activeFallback) ACTIVE else INACTIVE
    }
}

@Keep
enum class AdminAccountStatus(val label: String) {
    PENDING_BACKEND("Pending Backend"),
    ACTIVE("Active"),
    INACTIVE("Inactive"),
    RESET_REQUIRED("Reset Required");

    companion object {
        fun fromRaw(raw: String?): AdminAccountStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING_BACKEND
    }
}

enum class HospitalFilter {
    ALL,
    ACTIVE,
    INACTIVE,
    SUSPENDED,
    WITH_ADMIN,
}

@Keep
@IgnoreExtraProperties
data class HospitalAdminIndexRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val adminUserId: String = "",
    val adminEmailLower: String = "",
    val adminFullName: String = "",
    val adminMobile: String = "",
    val adminUid: String? = null,
    val active: Boolean = true,
    val status: String = AdminAccountStatus.PENDING_BACKEND.name,
    val mustChangePasswordOnFirstLogin: Boolean = true,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): AdminAccountStatus = AdminAccountStatus.fromRaw(status)
}

data class HospitalRegistrationInput(
    val hospitalId: String,
    val name: String,
    val registrationNumber: String,
    val hospitalType: HospitalType,
    val email: String,
    val officialMobile: String,
    val address: String,
    val city: String,
    val district: String,
    val state: String,
    val pinCode: String,
    val logoUri: String?,
    val contactPerson: String,
    val registrationDateIso: String,
    val status: HospitalStatus,
)

data class HospitalAdminInput(
    val hospitalId: String,
    val fullName: String,
    val mobile: String,
    val email: String,
    val userId: String,
    val temporaryPassword: String,
)

sealed interface AdminProvisionResult {
    data class Provisioned(
        val adminUid: String,
        val status: AdminAccountStatus,
        val message: String,
    ) : AdminProvisionResult

    data class BackendNotConfigured(
        val message: String,
    ) : AdminProvisionResult

    data class Duplicate(
        val message: String,
    ) : AdminProvisionResult

    data class Error(
        val message: String,
    ) : AdminProvisionResult
}
