package com.example.domain.usecase

import com.example.models.Hospital
import com.example.models.HospitalSubscription
import com.example.models.PlanDurationUnit
import com.example.models.SubscriptionAccessDecision
import com.example.models.SubscriptionStatus
import com.google.firebase.Timestamp
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Pure domain policy for server-authoritative subscription expiry, access enforcement,
 * INR paise parsing/formatting, duplicate-active detection, and warning thresholds.
 * Always pass a server-authoritative timestamp when available; Firestore Security Rules
 * independently enforce `request.time` on every protected tenant read/write.
 */
object SubscriptionAccessPolicy {

    private const val ISO_DATE_PATTERN = "yyyy-MM-dd"
    private val UTC_ZONE: TimeZone = TimeZone.getTimeZone("UTC")

    fun parseIsoDateToStartOfDayUtc(iso: String): Timestamp? {
        val trimmed = iso.trim()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) return null
        return runCatching {
            val sdf = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
                isLenient = false
                timeZone = UTC_ZONE
            }
            val parsed = sdf.parse(trimmed) ?: return null
            Timestamp(parsed)
        }.getOrNull()
    }

    fun parseIsoDateToEndOfDayUtc(iso: String): Timestamp? {
        val start = parseIsoDateToStartOfDayUtc(iso) ?: return null
        val cal = Calendar.getInstance(UTC_ZONE).apply {
            time = start.toDate()
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 0)
        }
        return Timestamp(cal.time)
    }

    fun formatTimestampToIsoUtc(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return ""
        val sdf = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
            timeZone = UTC_ZONE
        }
        return sdf.format(date)
    }

    fun addDurationToIsoDate(
        startIso: String,
        durationValue: Long,
        unit: PlanDurationUnit,
    ): String? {
        val start = parseIsoDateToStartOfDayUtc(startIso) ?: return null
        val safeVal = durationValue.coerceAtLeast(1L).toInt()
        val cal = Calendar.getInstance(UTC_ZONE).apply {
            time = start.toDate()
            when (unit) {
                PlanDurationUnit.DAYS -> add(Calendar.DAY_OF_YEAR, safeVal)
                PlanDurationUnit.MONTHS -> add(Calendar.MONTH, safeVal)
                PlanDurationUnit.YEARS -> add(Calendar.YEAR, safeVal)
            }
        }
        return formatTimestampToIsoUtc(Timestamp(cal.time))
    }

    fun addDaysToTimestamp(timestamp: Timestamp, days: Long): Timestamp {
        val millis = timestamp.toDate().time + TimeUnit.DAYS.toMillis(days.coerceAtLeast(1L))
        return Timestamp(Date(millis))
    }

    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        return runCatching {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            val paise = bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP)
            val result = paise.longValueExact()
            if (result > 10_000_000_000L) null else result
        }.getOrNull()
    }

    fun formatPaiseAsCurrency(paise: Long, currency: String = "INR"): String {
        val amount = BigDecimal.valueOf(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        val locale = if (currency.equals("INR", ignoreCase = true)) Locale("en", "IN") else Locale.US
        val formatter = NumberFormat.getCurrencyInstance(locale)
        runCatching { formatter.currency = java.util.Currency.getInstance(currency.uppercase(Locale.US)) }
        return formatter.format(amount)
    }

    fun parseWarningDaysList(rawCsv: String): List<Long>? {
        val trimmed = rawCsv.trim()
        if (trimmed.isEmpty()) return emptyList()
        val parts = trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 10) return null
        val parsed = parts.map { token ->
            val n = token.toLongOrNull() ?: return null
            if (n < 1L || n > 365L) return null
            n
        }
        return parsed.distinct().sortedDescending()
    }

    fun resolveEffectiveStatus(
        rawStatus: SubscriptionStatus,
        expiryAt: Timestamp?,
        cancellationEffectiveAt: Timestamp?,
        referenceTimeEpochMs: Long,
    ): SubscriptionStatus = when (rawStatus) {
        SubscriptionStatus.SUSPENDED -> SubscriptionStatus.SUSPENDED
        SubscriptionStatus.PENDING -> SubscriptionStatus.PENDING
        SubscriptionStatus.EXPIRED -> SubscriptionStatus.EXPIRED
        SubscriptionStatus.CANCELLED -> {
            val cancelMs = cancellationEffectiveAt?.toDate()?.time
            val expiryMs = expiryAt?.toDate()?.time
            if (cancelMs == null || referenceTimeEpochMs >= cancelMs || (expiryMs != null && referenceTimeEpochMs >= expiryMs)) {
                SubscriptionStatus.CANCELLED
            } else {
                SubscriptionStatus.ACTIVE
            }
        }
        SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL -> {
            val expiryMs = expiryAt?.toDate()?.time
            if (expiryMs != null && referenceTimeEpochMs >= expiryMs) {
                SubscriptionStatus.EXPIRED
            } else {
                rawStatus
            }
        }
    }

    fun computeDaysRemaining(expiryAt: Timestamp?, referenceTimeEpochMs: Long): Long {
        val expiryMs = expiryAt?.toDate()?.time ?: return 0L
        val diff = expiryMs - referenceTimeEpochMs
        if (diff <= 0L) return 0L
        return TimeUnit.MILLISECONDS.toDays(diff) + if (diff % TimeUnit.DAYS.toMillis(1L) > 0L) 1L else 0L
    }

    fun matchedWarningThreshold(
        effectiveStatus: SubscriptionStatus,
        daysRemaining: Long,
        warningDays: List<Long>,
    ): Long? {
        if (effectiveStatus != SubscriptionStatus.ACTIVE && effectiveStatus != SubscriptionStatus.TRIAL) {
            return null
        }
        if (daysRemaining <= 0L) return null
        val sortedAsc = warningDays.filter { it > 0L }.distinct().sorted()
        return sortedAsc.firstOrNull { daysRemaining <= it }
    }

    fun hasActiveOrTrialOverlap(
        existingSubscriptions: List<HospitalSubscription>,
        referenceTimeEpochMs: Long,
    ): Boolean = existingSubscriptions.any { sub ->
        val eff = resolveEffectiveStatus(
            rawStatus = sub.parsedStatus(),
            expiryAt = sub.expiryAt,
            cancellationEffectiveAt = sub.cancellationEffectiveAt,
            referenceTimeEpochMs = referenceTimeEpochMs,
        )
        eff == SubscriptionStatus.ACTIVE || eff == SubscriptionStatus.TRIAL
    }

    fun evaluateHospitalAccess(
        hospital: Hospital,
        subscription: HospitalSubscription?,
        isSuperAdmin: Boolean,
        referenceTimeEpochMs: Long,
        fallbackWarningDays: List<Long> = emptyList(),
    ): SubscriptionAccessDecision {
        if (isSuperAdmin) {
            return SubscriptionAccessDecision.Allowed(
                effectiveStatus = subscription?.parsedStatus() ?: SubscriptionStatus.ACTIVE,
                daysRemaining = subscription?.let { computeDaysRemaining(it.expiryAt, referenceTimeEpochMs) } ?: Long.MAX_VALUE,
                warningThresholdDays = null,
            )
        }

        // Backward compatibility for Phase 1–3 hospitals without an assigned subscription field yet.
        val rawStatusStr = subscription?.status ?: hospital.subscriptionStatus
        if (rawStatusStr.isNullOrBlank()) {
            return SubscriptionAccessDecision.Allowed(
                effectiveStatus = SubscriptionStatus.ACTIVE,
                daysRemaining = Long.MAX_VALUE,
                warningThresholdDays = null,
            )
        }

        val rawStatus = SubscriptionStatus.fromRaw(rawStatusStr)
        val expiry = subscription?.expiryAt ?: hospital.subscriptionExpiryAt
        val cancelAt = subscription?.cancellationEffectiveAt ?: hospital.subscriptionCancelEffectiveAt
        val planName = subscription?.planNameSnapshot ?: hospital.subscriptionPlanName.orEmpty().ifBlank { "Subscription" }
        val warningList = subscription?.warningDays?.takeIf { it.isNotEmpty() } ?: fallbackWarningDays

        val effective = resolveEffectiveStatus(
            rawStatus = rawStatus,
            expiryAt = expiry,
            cancellationEffectiveAt = cancelAt,
            referenceTimeEpochMs = referenceTimeEpochMs,
        )

        return when (effective) {
            SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL -> {
                val days = computeDaysRemaining(expiry, referenceTimeEpochMs)
                SubscriptionAccessDecision.Allowed(
                    effectiveStatus = effective,
                    daysRemaining = days,
                    warningThresholdDays = matchedWarningThreshold(effective, days, warningList),
                )
            }
            SubscriptionStatus.EXPIRED -> SubscriptionAccessDecision.Blocked(
                effectiveStatus = SubscriptionStatus.EXPIRED,
                hospitalName = hospital.name,
                planName = planName,
                expiryAtEpochMs = expiry?.toDate()?.time,
                cancellationEffectiveAtEpochMs = cancelAt?.toDate()?.time,
                reason = "Your hospital subscription has expired. Contact your platform administrator to renew access. All hospital data remains safely preserved.",
            )
            SubscriptionStatus.SUSPENDED -> SubscriptionAccessDecision.Blocked(
                effectiveStatus = SubscriptionStatus.SUSPENDED,
                hospitalName = hospital.name,
                planName = planName,
                expiryAtEpochMs = expiry?.toDate()?.time,
                cancellationEffectiveAtEpochMs = cancelAt?.toDate()?.time,
                reason = "Your hospital subscription is suspended. Operational HRMS access is paused until reactivated. No hospital records were deleted.",
            )
            SubscriptionStatus.CANCELLED -> SubscriptionAccessDecision.Blocked(
                effectiveStatus = SubscriptionStatus.CANCELLED,
                hospitalName = hospital.name,
                planName = planName,
                expiryAtEpochMs = expiry?.toDate()?.time,
                cancellationEffectiveAtEpochMs = cancelAt?.toDate()?.time,
                reason = "Your hospital subscription has been cancelled and is no longer active. Contact your platform administrator to restore access.",
            )
            SubscriptionStatus.PENDING -> SubscriptionAccessDecision.Blocked(
                effectiveStatus = SubscriptionStatus.PENDING,
                hospitalName = hospital.name,
                planName = planName,
                expiryAtEpochMs = expiry?.toDate()?.time,
                cancellationEffectiveAtEpochMs = cancelAt?.toDate()?.time,
                reason = "Your hospital subscription is pending activation. Operational HRMS access will unlock once activated by the Super Admin.",
            )
        }
    }
}
