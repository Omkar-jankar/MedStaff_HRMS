package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class AuthMethod {
    GOOGLE_SIGN_IN,
    TRUSTED_BACKEND;

    companion object {
        fun fromRaw(raw: String?): AuthMethod =
            entries.firstOrNull { it.name == raw } ?: GOOGLE_SIGN_IN
    }
}

@Keep
enum class PlatformAuditEventType {
    BOOTSTRAP_LOCKED,
    LOGIN_SUCCESS,
    LOGIN_FAILED,
    ACCOUNT_LOCKED,
    UNAUTHORIZED_ACCESS,
    SESSION_CREATED,
    SESSION_EXPIRED,
    SESSION_REVALIDATED,
    LOGOUT,
    SECURITY_ALERT_ACKNOWLEDGED,
    RECOVERY_REQUESTED,
    HOSPITAL_CREATED,
    HOSPITAL_UPDATED,
    HOSPITAL_ACTIVATED,
    HOSPITAL_DEACTIVATED,
    HOSPITAL_SUSPENDED,
    HOSPITAL_ADMIN_CREATED,
    HOSPITAL_ADMIN_ACTIVATED,
    HOSPITAL_ADMIN_DEACTIVATED,
    HOSPITAL_ADMIN_RESET_REQUESTED,
    SUBSCRIPTION_PLAN_CREATED,
    SUBSCRIPTION_PLAN_UPDATED,
    SUBSCRIPTION_PLAN_DEACTIVATED,
    SUBSCRIPTION_ASSIGNED,
    SUBSCRIPTION_ACTIVATED,
    SUBSCRIPTION_SUSPENDED,
    SUBSCRIPTION_RENEWED,
    SUBSCRIPTION_EXTENDED,
    SUBSCRIPTION_CANCELLED,
    SUBSCRIPTION_MARKED_EXPIRED,
    SUBSCRIPTION_WARNING_CONFIG_UPDATED,
    SUBSCRIPTION_EXPIRY_REFRESHED,
    PASSWORD_CHANGED,
    PASSWORD_RESET_COMPLETED,
    SESSION_REVOKED,
    TOKEN_REFRESHED,
    SUSPICIOUS_ACTIVITY_DETECTED,
    AUTH_SECURITY_CONFIG_UPDATED,
    HR_ACCOUNT_CREATED,
    HR_ACCOUNT_EDITED,
    HR_ACCOUNT_ACTIVATED,
    HR_ACCOUNT_DEACTIVATED,
    HR_PERMISSIONS_CHANGED,
    HR_PASSWORD_RESET_REQUESTED,
    UNAUTHORIZED_HR_ACTION,
    DEPARTMENT_CREATED,
    DEPARTMENT_UPDATED,
    DEPARTMENT_ACTIVATED,
    DEPARTMENT_DEACTIVATED,
    DESIGNATION_CREATED,
    DESIGNATION_UPDATED,
    DESIGNATION_ACTIVATED,
    DESIGNATION_DEACTIVATED,
    DEPARTMENT_PERMISSION_CHANGED,
    DESIGNATION_PERMISSION_CHANGED,
    EMPLOYEE_CREATED,
    EMPLOYEE_UPDATED,
    EMPLOYEE_ACTIVATED,
    EMPLOYEE_DEACTIVATED,
    EMPLOYEE_REACTIVATED,
    DUPLICATE_REGISTRATION_REJECTED,
    ACCOUNT_PROVISIONING_STATUS_CHANGED,
    EMPLOYEE_DOCUMENT_CREATED,
    EMPLOYEE_DOCUMENT_UPDATED,
    EMPLOYEE_DOCUMENT_VERIFIED,
    EMPLOYEE_DOCUMENT_REJECTED,
    EMPLOYEE_DOCUMENT_ARCHIVED,
    EMPLOYEE_ID_CARD_GENERATED,
    EMPLOYEE_ID_CARD_UPDATED,
    JOINING_RECORD_CREATED,
    JOINING_RECORD_UPDATED,
    JOINING_CHECKLIST_UPDATED,
    PROBATION_STARTED,
    PROBATION_REVIEWED,
    PROBATION_EXTENDED,
    EMPLOYEE_CONFIRMED,
    SHIFT_CREATED,
    SHIFT_UPDATED,
    SHIFT_ACTIVATED,
    SHIFT_DEACTIVATED,
    SHIFT_TIMING_UPDATED,
    SHIFT_BREAK_POLICY_UPDATED,
    SHIFT_ATTENDANCE_POLICY_UPDATED,
    SHIFT_ASSIGNED,
    SHIFT_ASSIGNMENT_UPDATED,
    SHIFT_ASSIGNMENT_REASSIGNED,
    SHIFT_ASSIGNMENT_CANCELLED,
    SHIFT_BULK_ASSIGNED,
    HOLIDAY_CREATED,
    HOLIDAY_UPDATED,
    HOLIDAY_ACTIVATED,
    HOLIDAY_DEACTIVATED,
    WEEKLY_OFF_POLICY_CREATED,
    WEEKLY_OFF_POLICY_UPDATED,
    WEEKLY_OFF_EXCEPTION_CREATED,
    ROTATION_PATTERN_CREATED,
    ROTATION_PATTERN_UPDATED,
    DUTY_ROSTER_CREATED,
    DUTY_ROSTER_UPDATED,
    DUTY_ROSTER_PUBLISHED,
    DUTY_ROSTER_REVISED,
    DUTY_ROSTER_ARCHIVED,
    DUTY_ROSTER_ENTRY_ADDED,
    DUTY_ROSTER_ENTRY_UPDATED,
    DUTY_ROSTER_CONFLICT_REVIEWED,
    STAFFING_REQUIREMENT_CREATED,
    STAFFING_REQUIREMENT_UPDATED,
    STAFF_SHORTAGE_DETECTED,
    STAFF_SHORTAGE_RESOLVED,
    REPLACEMENT_REQUESTED,
    REPLACEMENT_APPROVED,
    REPLACEMENT_REJECTED,
    REPLACEMENT_EXECUTED,
    REPLACEMENT_CANCELLED;

    companion object {
        fun fromRaw(raw: String?): PlatformAuditEventType =
            entries.firstOrNull { it.name == raw } ?: UNAUTHORIZED_ACCESS
    }
}

@Keep
enum class AuditOutcome {
    SUCCESS,
    DENIED,
    LOCKED,
    INFO;

    companion object {
        fun fromRaw(raw: String?): AuditOutcome =
            entries.firstOrNull { it.name == raw } ?: INFO
    }
}

@Keep
enum class AlertSeverity {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL;

    companion object {
        fun fromRaw(raw: String?): AlertSeverity =
            entries.firstOrNull { it.name == raw } ?: LOW
    }
}

@Keep
@IgnoreExtraProperties
data class PlatformAuditLog(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorIdentifierMasked: String = "",
    val eventType: String = PlatformAuditEventType.UNAUTHORIZED_ACCESS.name,
    val outcome: String = AuditOutcome.INFO.name,
    val reasonCode: String = "",
    val sessionId: String? = null,
    val role: String? = null,
    val deviceReference: String? = null,
    val hospitalId: String? = null,
    val subscriptionId: String? = null,
    val previousStatus: String? = null,
    val newStatus: String? = null,
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun parsedEventType(): PlatformAuditEventType = PlatformAuditEventType.fromRaw(eventType)
    fun parsedOutcome(): AuditOutcome = AuditOutcome.fromRaw(outcome)
}

@Keep
@IgnoreExtraProperties
data class SecurityAlert(
    @DocumentId val id: String = "",
    val severity: String = AlertSeverity.LOW.name,
    val category: String = "",
    val message: String = "",
    val acknowledged: Boolean = false,
    val acknowledgedByUid: String? = null,
    val acknowledgedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedSeverity(): AlertSeverity = AlertSeverity.fromRaw(severity)
}

@Keep
@IgnoreExtraProperties
data class SuperAdminLockInfo(
    val initialized: Boolean = false,
    val superAdminUid: String = "",
    val bootstrapMethod: String = "",
    val lockedAt: Timestamp? = null,
)

data class SuperAdminSessionInfo(
    val sessionId: String,
    val uid: String,
    val displayLabel: String,
    val authMethod: AuthMethod,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val lastValidatedAtEpochMs: Long,
) {
    fun isExpired(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        nowEpochMs >= expiresAtEpochMs

    fun remainingSeconds(nowEpochMs: Long = System.currentTimeMillis()): Long =
        ((expiresAtEpochMs - nowEpochMs) / 1000L).coerceAtLeast(0L)
}

data class PlatformMetrics(
    val totalHospitals: Int = 0,
    val activeHospitals: Int = 0,
    val inactiveHospitals: Int = 0,
    val suspendedHospitals: Int = 0,
    val totalHospitalAdmins: Int = 0,
    val totalHrUsers: Int = 0,
    val totalEmployees: Int = 0,
    val subscriptionMetrics: SubscriptionMetrics = SubscriptionMetrics(),
    val hasLiveStats: Boolean = false,
)

sealed interface SuperAdminAuthResult {
    data class Authenticated(
        val uid: String,
        val customToken: String,
        val sessionId: String,
        val displayName: String,
        val expiresInSeconds: Long,
    ) : SuperAdminAuthResult

    data class InvalidCredentials(
        val message: String,
        val attemptsRemaining: Int? = null,
    ) : SuperAdminAuthResult

    data class AccountInactive(val message: String) : SuperAdminAuthResult

    data class AccountLocked(
        val message: String,
        val retryAfterSeconds: Long,
    ) : SuperAdminAuthResult

    data class BackendNotConfigured(val message: String) : SuperAdminAuthResult

    data class Error(val message: String) : SuperAdminAuthResult
}

data class BootstrapStatus(
    val initialized: Boolean,
    val locked: Boolean,
    val source: String,
)

sealed interface SuperAdminGateState {
    data object Checking : SuperAdminGateState
    data object Unauthenticated : SuperAdminGateState
    data class Unauthorized(val maskedIdentifier: String, val reason: String) : SuperAdminGateState
    data class SessionExpired(val previousMaskedId: String) : SuperAdminGateState
    data class Authorized(val session: SuperAdminSessionInfo) : SuperAdminGateState
}
