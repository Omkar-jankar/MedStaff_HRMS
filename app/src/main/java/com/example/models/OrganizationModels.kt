package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class Hospital(
    @DocumentId val id: String = "",
    val hospitalCode: String = "",
    val name: String = "",
    val registrationNumber: String? = null,
    val hospitalType: String? = null,
    val email: String? = null,
    val officialMobile: String? = null,
    val address: String? = null,
    val city: String = "",
    val district: String? = null,
    val state: String = "",
    val pinCode: String? = null,
    val logoUri: String? = null,
    val contactPerson: String? = null,
    val registrationDateIso: String? = null,
    val status: String? = null,
    val timezone: String = "Asia/Kolkata",
    val active: Boolean = true,
    val adminUids: List<String> = emptyList(),
    val primaryAdminUid: String? = null,
    val primaryAdminUserId: String? = null,
    val primaryAdminName: String? = null,
    val primaryAdminEmail: String? = null,
    val primaryAdminMobile: String? = null,
    val primaryAdminStatus: String? = null,
    val mustChangePasswordOnFirstLogin: Boolean = true,
    val activeSubscriptionId: String? = null,
    val subscriptionPlanId: String? = null,
    val subscriptionPlanName: String? = null,
    val subscriptionStatus: String? = null,
    val subscriptionStartAt: Timestamp? = null,
    val subscriptionExpiryAt: Timestamp? = null,
    val subscriptionCancelEffectiveAt: Timestamp? = null,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): HospitalStatus = HospitalStatus.fromRaw(status, activeFallback = active)
    fun parsedType(): HospitalType = HospitalType.fromRaw(hospitalType)
    fun parsedAdminStatus(): AdminAccountStatus? =
        primaryAdminStatus?.let { AdminAccountStatus.fromRaw(it) }
    fun parsedSubscriptionStatus(): SubscriptionStatus? =
        subscriptionStatus?.takeIf { it.isNotBlank() }?.let { SubscriptionStatus.fromRaw(it) }
    fun hasInitialAdmin(): Boolean =
        !primaryAdminUserId.isNullOrBlank() || !primaryAdminUid.isNullOrBlank()
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val hospitalId: String? = null,
    val role: String = UserRole.EMPLOYEE.name,
    val employeeId: String? = null,
    val preferredLanguage: String = SupportedLanguage.ENGLISH.code,
    val fcmTokens: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedRole(): UserRole = UserRole.fromRaw(role)
    fun parsedLanguage(): SupportedLanguage = SupportedLanguage.fromCode(preferredLanguage)
}

@Keep
@IgnoreExtraProperties
data class Department(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val code: String = "",
    val name: String = "",
    val normalizedName: String? = null,
    val normalizedCode: String? = null,
    val description: String? = null,
    val headEmployeeId: String? = null,
    val status: String? = null,
    val active: Boolean = true,
    val createdByUid: String? = null,
    val updatedByUid: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): OrgStatus = OrgStatus.fromRaw(status, activeFallback = active)
    fun isActive(): Boolean = parsedStatus() == OrgStatus.ACTIVE && active
}

@Keep
@IgnoreExtraProperties
data class Designation(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val code: String = "",
    val title: String = "",
    val normalizedName: String? = null,
    val normalizedCode: String? = null,
    val departmentId: String = "",
    val description: String? = null,
    val gradeLevel: Long = 1L,
    val status: String? = null,
    val active: Boolean = true,
    val createdByUid: String? = null,
    val updatedByUid: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val name: String get() = title
    fun parsedStatus(): OrgStatus = OrgStatus.fromRaw(status, activeFallback = active)
    fun isActive(): Boolean = parsedStatus() == OrgStatus.ACTIVE && active
}

@Keep
@IgnoreExtraProperties
data class Employee(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val userId: String = "",
    val employeeCode: String = "",
    val fullName: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employmentStatus: String = EmploymentStatus.ACTIVE.name,
    val joiningDateIso: String = "",
    val email: String? = null,
    val phone: String? = null,
    val mobileNormalized: String? = null,
    val emailLower: String? = null,
    val dateOfBirthIso: String? = null,
    val gender: String? = null,
    val address: String? = null,
    val employmentType: String? = null,
    val profilePhotoLocalUri: String? = null,
    val profilePhotoUploadStatus: String? = null,
    val salaryStructureRef: String? = null,
    val provisioningStatus: String? = null,
    val loginActive: Boolean = false,
    val active: Boolean = true,
    val rejoinedAtIso: String? = null,
    val rehireHistory: List<String> = emptyList(),
    val createdByUid: String? = null,
    val updatedByUid: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): EmploymentStatus = EmploymentStatus.fromRaw(employmentStatus)
    fun isRecordActive(): Boolean = active && parsedStatus() == EmploymentStatus.ACTIVE
    fun parsedProvisioningStatus(): HrAccountStatus =
        HrAccountStatus.fromRaw(provisioningStatus ?: HrAccountStatus.PENDING_BACKEND.name)
    fun parsedEmploymentType(): EmploymentType = EmploymentType.fromRaw(employmentType)
    fun parsedGender(): EmployeeGender? = gender?.takeIf { it.isNotBlank() }?.let { EmployeeGender.fromRaw(it) }
    fun parsedPhotoStatus(): PhotoUploadStatus = PhotoUploadStatus.fromRaw(profilePhotoUploadStatus)
}
