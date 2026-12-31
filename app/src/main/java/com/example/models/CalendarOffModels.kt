package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class HolidayType(val label: String, val badgeCode: String) {
    NATIONAL("National", "NAT"),
    FESTIVAL("Festival", "FST"),
    HOSPITAL("Hospital", "HSP"),
    OPTIONAL("Optional", "OPT"),
    CUSTOM("Custom", "CST");

    companion object {
        fun fromRaw(raw: String?): HolidayType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM
    }
}

@Keep
enum class CalendarEntityStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String?): CalendarEntityStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

@Keep
enum class CalendarScopeType(val label: String) {
    HOSPITAL("Entire Hospital"),
    DEPARTMENT("Department"),
    EMPLOYEE("Employee");

    companion object {
        fun fromRaw(raw: String?): CalendarScopeType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HOSPITAL
    }
}

@Keep
enum class WeekdayOption(val label: String, val shortLabel: String, val calendarDayConst: Int) {
    SUNDAY("Sunday", "Sun", java.util.Calendar.SUNDAY),
    MONDAY("Monday", "Mon", java.util.Calendar.MONDAY),
    TUESDAY("Tuesday", "Tue", java.util.Calendar.TUESDAY),
    WEDNESDAY("Wednesday", "Wed", java.util.Calendar.WEDNESDAY),
    THURSDAY("Thursday", "Thu", java.util.Calendar.THURSDAY),
    FRIDAY("Friday", "Fri", java.util.Calendar.FRIDAY),
    SATURDAY("Saturday", "Sat", java.util.Calendar.SATURDAY);

    companion object {
        fun fromRaw(raw: String?): WeekdayOption? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }

        fun fromCalendarDay(dayOfWeek: Int): WeekdayOption =
            entries.firstOrNull { it.calendarDayConst == dayOfWeek } ?: SUNDAY
    }
}

@Keep
enum class RotationCycleType(val label: String, val defaultCycleDays: Int) {
    WEEKLY("Weekly", 7),
    EVERY_TWO_WEEKS("Every 2 Weeks", 14),
    MONTHLY("Monthly", 30),
    CUSTOM("Custom", 21);

    companion object {
        fun fromRaw(raw: String?): RotationCycleType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WEEKLY
    }
}

@Keep
enum class CalendarNotificationCategory(val label: String) {
    HOLIDAY_ADDED("New Holiday Added"),
    HOLIDAY_UPDATED("Holiday Updated"),
    UPCOMING_HOLIDAY("Upcoming Holiday"),
    WEEKLY_OFF_CHANGED("Weekly Off Changed"),
    ROTATIONAL_WEEKLY_OFF_UPDATED("Rotational Weekly Off Updated"),
}

enum class CalendarViewTab(val label: String) {
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    HOLIDAYS("Holidays"),
    WEEKLY_OFF("Weekly Off"),
    ROTATIONS("Rotations"),
    EXCEPTIONS("Exceptions"),
    CONFLICTS("Conflicts"),
}

@Keep
@IgnoreExtraProperties
data class HolidayRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val dateIso: String = "",
    val holidayType: String = HolidayType.CUSTOM.name,
    val description: String = "",
    val scopeType: String = CalendarScopeType.HOSPITAL.name,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableEmployeeIds: List<String> = emptyList(),
    val paid: Boolean = true,
    val recurringYearly: Boolean = false,
    val referencedByRecords: Boolean = false,
    val status: String = CalendarEntityStatus.ACTIVE.name,
    val createdByUid: String = "",
    val createdByLabel: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): HolidayType = HolidayType.fromRaw(holidayType)
    fun parsedStatus(): CalendarEntityStatus = CalendarEntityStatus.fromRaw(status)
    fun parsedScope(): CalendarScopeType = CalendarScopeType.fromRaw(scopeType)
    fun isActive(): Boolean = parsedStatus() == CalendarEntityStatus.ACTIVE
}

@Keep
@IgnoreExtraProperties
data class WeeklyOffPolicy(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val scopeType: String = CalendarScopeType.HOSPITAL.name,
    val departmentId: String? = null,
    val departmentName: String? = null,
    val employeeId: String? = null,
    val employeeCode: String? = null,
    val employeeName: String? = null,
    val employeeUserId: String? = null,
    val weeklyOffDays: List<String> = emptyList(),
    val effectiveFromIso: String = "",
    val effectiveToIso: String? = null,
    val status: String = CalendarEntityStatus.ACTIVE.name,
    val notes: String = "",
    val createdByUid: String = "",
    val createdByLabel: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): CalendarEntityStatus = CalendarEntityStatus.fromRaw(status)
    fun parsedScope(): CalendarScopeType = CalendarScopeType.fromRaw(scopeType)
    fun isActive(): Boolean = parsedStatus() == CalendarEntityStatus.ACTIVE
    fun parsedDays(): List<WeekdayOption> = weeklyOffDays.mapNotNull { WeekdayOption.fromRaw(it) }.distinct()
}

/**
 * Configurable rotational weekly-off pattern.
 * `cycleDaysMap` is a list of comma-separated weekday names per cycle unit:
 * - WEEKLY: 1 entry (cycle slot 0)
 * - EVERY_TWO_WEEKS: 2 entries (week 0, week 1)
 * - MONTHLY: 1..12 entries (month offset mod entries.size)
 * - CUSTOM: entries indexed by `(daysSinceStart / customStepDays) mod entries.size`
 */
@Keep
@IgnoreExtraProperties
data class RotationPattern(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val cycleType: String = RotationCycleType.WEEKLY.name,
    val customCycleDays: Int = 7,
    val slotOffDaysCsv: List<String> = emptyList(),
    val scopeType: String = CalendarScopeType.DEPARTMENT.name,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableEmployeeIds: List<String> = emptyList(),
    val effectiveFromIso: String = "",
    val effectiveToIso: String? = null,
    val status: String = CalendarEntityStatus.ACTIVE.name,
    val notes: String = "",
    val createdByUid: String = "",
    val createdByLabel: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedCycle(): RotationCycleType = RotationCycleType.fromRaw(cycleType)
    fun parsedStatus(): CalendarEntityStatus = CalendarEntityStatus.fromRaw(status)
    fun parsedScope(): CalendarScopeType = CalendarScopeType.fromRaw(scopeType)
    fun isActive(): Boolean = parsedStatus() == CalendarEntityStatus.ACTIVE

    fun parsedSlots(): List<List<WeekdayOption>> = slotOffDaysCsv.map { csv ->
        csv.split(",").mapNotNull { WeekdayOption.fromRaw(it) }.distinct()
    }
}

@Keep
@IgnoreExtraProperties
data class WeeklyOffException(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String? = null,
    val originalWeeklyOffDays: List<String> = emptyList(),
    val revisedWeeklyOffDays: List<String> = emptyList(),
    val effectiveDateIso: String = "",
    val reason: String = "",
    val approvedByUid: String = "",
    val approvedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun parsedOriginalDays(): List<WeekdayOption> = originalWeeklyOffDays.mapNotNull { WeekdayOption.fromRaw(it) }
    fun parsedRevisedDays(): List<WeekdayOption> = revisedWeeklyOffDays.mapNotNull { WeekdayOption.fromRaw(it) }
}

@Keep
@IgnoreExtraProperties
data class CalendarHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val action: String = "",
    val previousSummary: String = "",
    val newSummary: String = "",
    val reason: String? = null,
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CalendarAggregateStats(
    val totalHolidays: Int = 0,
    val activeHolidays: Int = 0,
    val recurringHolidays: Int = 0,
    val activeWeeklyOffPolicies: Int = 0,
    val activeRotationPatterns: Int = 0,
    val totalExceptions: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/** Resolved holiday occurrence for a specific calendar year (supports recurring yearly without DB duplication). */
data class ResolvedHoliday(
    val sourceHoliday: HolidayRecord,
    val effectiveDateIso: String,
    val isRecurringInstance: Boolean,
)

enum class ConflictKind(val label: String) {
    HOLIDAY("Holiday"),
    WEEKLY_OFF("Weekly Off"),
    BOTH("Holiday & Weekly Off"),
}

/** Read-only Phase 12 integration conflict warning — never mutates shift assignments. */
data class ShiftCalendarConflict(
    val assignmentId: String,
    val employeeId: String,
    val employeeCode: String,
    val employeeName: String,
    val shiftCode: String,
    val shiftName: String,
    val dateIso: String,
    val kind: ConflictKind,
    val details: String,
)

data class HolidayFormInput(
    val name: String = "",
    val dateIso: String = "",
    val holidayType: HolidayType = HolidayType.CUSTOM,
    val description: String = "",
    val scopeType: CalendarScopeType = CalendarScopeType.HOSPITAL,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableEmployeeIds: List<String> = emptyList(),
    val paid: Boolean = true,
    val recurringYearly: Boolean = false,
    val reason: String = "",
)

data class WeeklyOffPolicyFormInput(
    val name: String = "",
    val scopeType: CalendarScopeType = CalendarScopeType.HOSPITAL,
    val departmentId: String? = null,
    val employeeId: String? = null,
    val weeklyOffDays: List<WeekdayOption> = emptyList(),
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val notes: String = "",
    val reason: String = "",
)

data class RotationPatternFormInput(
    val name: String = "",
    val cycleType: RotationCycleType = RotationCycleType.WEEKLY,
    val customCycleDays: Int = 7,
    val slotOffDays: List<List<WeekdayOption>> = listOf(emptyList()),
    val scopeType: CalendarScopeType = CalendarScopeType.DEPARTMENT,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableEmployeeIds: List<String> = emptyList(),
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val notes: String = "",
    val reason: String = "",
)

data class WeeklyOffExceptionFormInput(
    val employeeId: String = "",
    val originalWeeklyOffDays: List<WeekdayOption> = emptyList(),
    val revisedWeeklyOffDays: List<WeekdayOption> = emptyList(),
    val effectiveDateIso: String = "",
    val reason: String = "",
)

data class CalendarFilter(
    val year: Int = 2027,
    val searchQuery: String = "",
    val departmentId: String? = null,
    val employeeId: String? = null,
    val holidayType: HolidayType? = null,
    val activeOnly: Boolean = false,
)

data class EmployeeCalendarSummary(
    val upcomingHolidays: List<ResolvedHoliday> = emptyList(),
    val yearHolidays: List<ResolvedHoliday> = emptyList(),
    val activeWeeklyOffDays: List<WeekdayOption> = emptyList(),
    val weeklyOffSourceLabel: String = "",
    val activePolicies: List<WeeklyOffPolicy> = emptyList(),
    val activeRotations: List<RotationPattern> = emptyList(),
    val exceptionHistory: List<WeeklyOffException> = emptyList(),
)
