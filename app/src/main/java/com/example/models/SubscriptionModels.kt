package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class PlanDurationUnit(val label: String) {
    DAYS("Days"),
    MONTHS("Months"),
    YEARS("Years");

    companion object {
        fun fromRaw(raw: String?): PlanDurationUnit =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MONTHS
    }
}

@Keep
enum class PlanStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String?, activeFallback: Boolean = true): PlanStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (activeFallback) ACTIVE else INACTIVE
    }
}

@Keep
enum class SubscriptionStatus(val label: String) {
    TRIAL("Trial"),
    ACTIVE("Active"),
    EXPIRED("Expired"),
    SUSPENDED("Suspended"),
    CANCELLED("Cancelled"),
    PENDING("Pending");

    companion object {
        fun fromRaw(raw: String?): SubscriptionStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class SubscriptionFilter {
    ALL,
    ACTIVE,
    TRIAL,
    EXPIRED,
    SUSPENDED,
    CANCELLED,
    PENDING,
    EXPIRING_SOON,
}

@Keep
@IgnoreExtraProperties
data class SubscriptionPlan(
    @DocumentId val id: String = "",
    val planCode: String = "",
    val name: String = "",
    val description: String = "",
    val durationValue: Long = 1L,
    val durationUnit: String = PlanDurationUnit.MONTHS.name,
    val pricePaise: Long = 0L,
    val currency: String = "INR",
    val maxEmployees: Long = 1L,
    val maxDepartments: Long = 1L,
    val maxHrUsers: Long = 1L,
    val trialAvailable: Boolean = false,
    val trialDurationDays: Long = 0L,
    val features: List<String> = emptyList(),
    val status: String = PlanStatus.ACTIVE.name,
    val active: Boolean = true,
    val expiryWarningDays: List<Long> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedDurationUnit(): PlanDurationUnit = PlanDurationUnit.fromRaw(durationUnit)
    fun parsedStatus(): PlanStatus = PlanStatus.fromRaw(status, activeFallback = active)
}

@Keep
@IgnoreExtraProperties
data class HospitalSubscription(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val planId: String = "",
    val planNameSnapshot: String = "",
    val planPricePaiseSnapshot: Long = 0L,
    val planCurrencySnapshot: String = "INR",
    val maxEmployeesSnapshot: Long = 1L,
    val maxDepartmentsSnapshot: Long = 1L,
    val maxHrUsersSnapshot: Long = 1L,
    val featuresSnapshot: List<String> = emptyList(),
    val status: String = SubscriptionStatus.PENDING.name,
    val startAt: Timestamp? = null,
    val expiryAt: Timestamp? = null,
    val trialEnabled: Boolean = false,
    val trialEndAt: Timestamp? = null,
    val cancellationEffectiveAt: Timestamp? = null,
    val allowOverlapOverride: Boolean = false,
    val warningDays: List<Long> = emptyList(),
    val internalNotes: String? = null,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): SubscriptionStatus = SubscriptionStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class SubscriptionHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val subscriptionId: String = "",
    val actorUid: String = "",
    val actorIdentifierMasked: String = "",
    val action: String = "",
    val previousStatus: String? = null,
    val newStatus: String = "",
    val note: String? = null,
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SubscriptionConfig(
    @DocumentId val id: String = "subscriptionConfig",
    val defaultWarningDays: List<Long> = emptyList(),
    val allowDuplicateActiveDefault: Boolean = false,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class SubscriptionPlanInput(
    val planCode: String,
    val name: String,
    val description: String,
    val durationValue: Long,
    val durationUnit: PlanDurationUnit,
    val priceRupeesInput: String,
    val currency: String,
    val maxEmployees: Long,
    val maxDepartments: Long,
    val maxHrUsers: Long,
    val trialAvailable: Boolean,
    val trialDurationDays: Long,
    val features: List<String>,
    val status: PlanStatus,
    val expiryWarningDays: List<Long>,
)

data class AssignSubscriptionInput(
    val hospitalId: String,
    val plan: SubscriptionPlan,
    val startDateIso: String,
    val expiryDateIso: String,
    val enableTrial: Boolean,
    val trialEndDateIso: String?,
    val initialStatus: SubscriptionStatus,
    val internalNotes: String,
    val warningDays: List<Long>,
    val allowOverlapOverride: Boolean,
)

data class SubscriptionOverviewItem(
    val hospitalId: String,
    val hospitalName: String,
    val hospitalCity: String,
    val subscription: HospitalSubscription,
    val effectiveStatus: SubscriptionStatus,
    val daysRemaining: Long,
    val matchedWarningThresholdDays: Long?,
)

data class SubscriptionMetrics(
    val totalSubscriptions: Int = 0,
    val activeSubscriptions: Int = 0,
    val trialSubscriptions: Int = 0,
    val expiredSubscriptions: Int = 0,
    val suspendedSubscriptions: Int = 0,
    val upcomingExpiries: Int = 0,
)

sealed interface SubscriptionAccessDecision {
    data class Allowed(
        val effectiveStatus: SubscriptionStatus,
        val daysRemaining: Long,
        val warningThresholdDays: Long?,
    ) : SubscriptionAccessDecision

    data class Blocked(
        val effectiveStatus: SubscriptionStatus,
        val hospitalName: String,
        val planName: String,
        val expiryAtEpochMs: Long?,
        val cancellationEffectiveAtEpochMs: Long?,
        val reason: String,
    ) : SubscriptionAccessDecision
}
