package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class ShiftType(val label: String) {
    MORNING("Morning"),
    EVENING("Evening"),
    NIGHT("Night"),
    GENERAL("General"),
    CUSTOM("Custom");

    companion object {
        fun fromRaw(raw: String?): ShiftType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM
    }
}

@Keep
enum class ShiftStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String?): ShiftStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

@Keep
enum class LateMarkAction(val label: String) {
    WARNING("Warning"),
    HALF_DAY("Half Day"),
    ADMIN_REVIEW("Admin Review");

    companion object {
        fun fromRaw(raw: String?): LateMarkAction =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WARNING
    }
}

@Keep
enum class HalfDayEvaluationPolicy(val label: String) {
    BELOW_HOURS("Below Working Hours"),
    LATE_THRESHOLD_EXCEEDED("Late Threshold Exceeded"),
    EITHER_CONDITION("Either Condition"),
    BOTH_CONDITIONS("Both Conditions");

    companion object {
        fun fromRaw(raw: String?): HalfDayEvaluationPolicy =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BELOW_HOURS
    }
}

@Keep
enum class BreakType(val label: String) {
    PAID("Paid"),
    UNPAID("Unpaid");

    companion object {
        fun fromRaw(raw: String?): BreakType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNPAID
    }
}

@Keep
enum class ShiftDayOfWeek(val shortLabel: String, val fullLabel: String) {
    MON("Mon", "Monday"),
    TUE("Tue", "Tuesday"),
    WED("Wed", "Wednesday"),
    THU("Thu", "Thursday"),
    FRI("Fri", "Friday"),
    SAT("Sat", "Saturday"),
    SUN("Sun", "Sunday");

    companion object {
        fun fromRaw(raw: String?): ShiftDayOfWeek? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

@Keep
@IgnoreExtraProperties
data class ShiftBreakEntry(
    val label: String = "",
    val startTimeLocal: String = "",
    val endTimeLocal: String = "",
    val durationMinutes: Int = 0,
    val breakType: String = BreakType.UNPAID.name,
) {
    fun parsedBreakType(): BreakType = BreakType.fromRaw(breakType)
}

/**
 * Hospital-configured custom shift stored at:
 * `/hospitals/{hospitalId}/shifts/{shiftId}`.
 *
 * Compatible with Phase 1 core fields (`hospitalId`, `name`, `shiftCode`,
 * `startTimeLocal`, `endTimeLocal`, `departmentId`, `overnight`, `active`,
 * `createdAt`, `updatedAt`) while storing full Phase 11 timing, break, grace,
 * late mark, and half-day policies without hardcoding hospital schedules.
 */
@Keep
@IgnoreExtraProperties
data class ShiftDefinition(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val shiftCode: String = "",
    val normalizedCode: String = "",
    val description: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val shiftType: String = ShiftType.CUSTOM.name,
    val status: String = ShiftStatus.ACTIVE.name,
    val active: Boolean = true,
    val startTimeLocal: String = "",
    val endTimeLocal: String = "",
    val hospitalTimezone: String = "Asia/Kolkata",
    val overnight: Boolean = false,
    val grossDurationMinutes: Int = 0,
    val breakDurationMinutes: Int = 0,
    val paidBreakMinutes: Int = 0,
    val unpaidBreakMinutes: Int = 0,
    val netWorkingMinutes: Int = 0,
    val breaks: List<ShiftBreakEntry> = emptyList(),
    val gracePeriodMinutes: Int = 0,
    val lateMarkAfterGrace: Boolean = true,
    val lateMarkThresholdMinutes: Int = 0,
    val maxLateMarksPerPeriod: Int = 3,
    val lateMarkPeriodDays: Int = 30,
    val lateMarkAction: String = LateMarkAction.WARNING.name,
    val halfDayWorkingHoursMinutes: Int = 0,
    val halfDayThresholdMinutes: Int = 0,
    val minimumPresenceMinutes: Int = 0,
    val halfDayEvaluationPolicy: String = HalfDayEvaluationPolicy.BELOW_HOURS.name,
    val minWorkingHoursMinutes: Int = 0,
    val maxWorkingHoursMinutes: Int = 0,
    val weeklyWorkingDays: List<String> = emptyList(),
    val assignedEmployeeCount: Int = 0,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): ShiftType = ShiftType.fromRaw(shiftType)
    fun parsedStatus(): ShiftStatus = if (active && status != ShiftStatus.INACTIVE.name) ShiftStatus.ACTIVE else ShiftStatus.INACTIVE
    fun parsedLateMarkAction(): LateMarkAction = LateMarkAction.fromRaw(lateMarkAction)
    fun parsedHalfDayPolicy(): HalfDayEvaluationPolicy = HalfDayEvaluationPolicy.fromRaw(halfDayEvaluationPolicy)
    fun isGeneralShift(): Boolean = departmentId.isNullOrBlank()
    fun totalBreakMinutes(): Int = paidBreakMinutes + unpaidBreakMinutes
}

/**
 * Immutable append-only history entry stored at:
 * `/hospitals/{hospitalId}/shifts/{shiftId}/history/{historyId}`.
 */
@Keep
@IgnoreExtraProperties
data class ShiftHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val shiftId: String = "",
    val action: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    val previousValues: String = "",
    val newValues: String = "",
    val reason: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Non-PII hospital aggregate shift counts stored at:
 * `/hospitals/{hospitalId}/shiftStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class ShiftAggregateStats(
    val totalShifts: Int = 0,
    val activeShifts: Int = 0,
    val inactiveShifts: Int = 0,
    val departmentCountWithShifts: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class DepartmentShiftCount(
    val departmentId: String?,
    val departmentName: String,
    val shiftCount: Int,
)

data class ShiftDashboardStats(
    val totalShifts: Int = 0,
    val activeShifts: Int = 0,
    val inactiveShifts: Int = 0,
    val departmentCounts: List<DepartmentShiftCount> = emptyList(),
    val recentlyUpdated: List<ShiftDefinition> = emptyList(),
)

data class ShiftFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val generalOnly: Boolean = false,
    val status: ShiftStatus? = null,
)

data class ShiftTimeCalculationResult(
    val isValid: Boolean,
    val error: String? = null,
    val startMinutesOfDay: Int = 0,
    val endMinutesOfDay: Int = 0,
    val overnight: Boolean = false,
    val grossDurationMinutes: Int = 0,
    val paidBreakMinutes: Int = 0,
    val unpaidBreakMinutes: Int = 0,
    val totalBreakMinutes: Int = 0,
    val netWorkingMinutes: Int = 0,
    val timezoneId: String = "",
)

data class ShiftFormInput(
    val name: String = "",
    val shiftCode: String = "",
    val description: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val shiftType: ShiftType = ShiftType.CUSTOM,
    val startTimeLocal: String = "",
    val endTimeLocal: String = "",
    val hospitalTimezone: String = "Asia/Kolkata",
    val breakDurationMinutes: Int = 0,
    val breaks: List<ShiftBreakEntry> = emptyList(),
    val gracePeriodMinutes: Int = 0,
    val lateMarkAfterGrace: Boolean = true,
    val lateMarkThresholdMinutes: Int = 0,
    val maxLateMarksPerPeriod: Int = 3,
    val lateMarkPeriodDays: Int = 30,
    val lateMarkAction: LateMarkAction = LateMarkAction.WARNING,
    val halfDayWorkingHoursMinutes: Int = 0,
    val halfDayThresholdMinutes: Int = 0,
    val minimumPresenceMinutes: Int = 0,
    val halfDayEvaluationPolicy: HalfDayEvaluationPolicy = HalfDayEvaluationPolicy.BELOW_HOURS,
    val minWorkingHoursMinutes: Int = 0,
    val maxWorkingHoursMinutes: Int = 0,
    val weeklyWorkingDays: List<ShiftDayOfWeek> = listOf(
        ShiftDayOfWeek.MON,
        ShiftDayOfWeek.TUE,
        ShiftDayOfWeek.WED,
        ShiftDayOfWeek.THU,
        ShiftDayOfWeek.FRI,
        ShiftDayOfWeek.SAT,
    ),
    val reason: String = "",
)
