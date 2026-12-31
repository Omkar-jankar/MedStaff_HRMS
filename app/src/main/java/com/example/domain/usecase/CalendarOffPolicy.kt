package com.example.domain.usecase

import com.example.models.CalendarEntityStatus
import com.example.models.CalendarFilter
import com.example.models.CalendarScopeType
import com.example.models.ConflictKind
import com.example.models.Employee
import com.example.models.EmployeeCalendarSummary
import com.example.models.HolidayFormInput
import com.example.models.HolidayRecord
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.ResolvedHoliday
import com.example.models.RotationCycleType
import com.example.models.RotationPattern
import com.example.models.RotationPatternFormInput
import com.example.models.ShiftAssignment
import com.example.models.ShiftCalendarConflict
import com.example.models.UserRole
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffExceptionFormInput
import com.example.models.WeeklyOffPolicy
import com.example.models.WeeklyOffPolicyFormInput
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class CalendarValidationResult(val isValid: Boolean, val error: String? = null)

/**
 * Pure domain logic for Phase 13 Weekly Off & Holiday Calendar.
 *
 * Key guarantees:
 * - Zero hardcoded holidays, dates, weekly-off defaults, or rotation patterns.
 * - API-24 safe date math (UTC Calendar).
 * - Deterministic duplicate lock keys for holidays (`dateIso + scope + targetId`).
 * - Deterministic date-based rotational weekly-off calculations.
 * - Strict RBAC reusing Phase 6 `HrAccountPolicy` with dedicated `holidayCalendarMgmt` (default false).
 * - Read-only Phase 12 conflict detection — never cancels or overwrites shift assignments.
 */
object CalendarOffPolicy {

    const val MAX_CONFLICT_SCAN_DAYS = 62

    fun weekdayOfDate(dateIso: String): WeekdayOption? {
        val cal = ShiftAssignmentPolicy.parseIsoDateToCalendar(dateIso) ?: return null
        return WeekdayOption.fromCalendarDay(cal.get(Calendar.DAY_OF_WEEK))
    }

    fun daysBetween(startIso: String, endIso: String): Long? {
        val start = ShiftAssignmentPolicy.parseIsoDateToCalendar(startIso) ?: return null
        val end = ShiftAssignmentPolicy.parseIsoDateToCalendar(endIso) ?: return null
        val diffMs = end.timeInMillis - start.timeInMillis
        return Math.floorDiv(diffMs, 86_400_000L)
    }

    fun monthsBetween(startIso: String, endIso: String): Int? {
        val s = ShiftAssignmentPolicy.parseIsoDateToCalendar(startIso) ?: return null
        val e = ShiftAssignmentPolicy.parseIsoDateToCalendar(endIso) ?: return null
        return (e.get(Calendar.YEAR) - s.get(Calendar.YEAR)) * 12 +
            (e.get(Calendar.MONTH) - s.get(Calendar.MONTH))
    }

    /** Generates safe Firestore lock key(s) for duplicate active holiday prevention. */
    fun holidayDuplicateLockKeys(
        dateIso: String,
        scopeType: CalendarScopeType,
        deptIds: List<String>,
        empIds: List<String>,
    ): List<String> {
        val d = dateIso.trim()
        return when (scopeType) {
            CalendarScopeType.HOSPITAL -> listOf("${d}_HOSP")
            CalendarScopeType.DEPARTMENT -> deptIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
                .map { "${d}_DEPT_${it.take(80)}" }
            CalendarScopeType.EMPLOYEE -> empIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
                .map { "${d}_EMP_${it.take(80)}" }
        }
    }

    fun validateHoliday(
        hospitalId: String,
        input: HolidayFormInput,
        validDeptIds: Set<String> = emptySet(),
        validEmpIds: Set<String> = emptySet(),
        existingHolidays: List<HolidayRecord> = emptyList(),
        excludeHolidayId: String? = null,
    ): CalendarValidationResult {
        val name = input.name.trim()
        if (name.length < 2 || name.length > 100) {
            return CalendarValidationResult(false, "Holiday name must be between 2 and 100 characters.")
        }
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.dateIso)) {
            return CalendarValidationResult(false, "Enter a valid holiday date (YYYY-MM-DD).")
        }
        if (input.description.trim().length > 400) {
            return CalendarValidationResult(false, "Description must not exceed 400 characters.")
        }
        when (input.scopeType) {
            CalendarScopeType.HOSPITAL -> Unit
            CalendarScopeType.DEPARTMENT -> {
                if (input.applicableDepartmentIds.isEmpty()) {
                    return CalendarValidationResult(false, "Select at least one department for a department-specific holiday.")
                }
                if (validDeptIds.isNotEmpty() && input.applicableDepartmentIds.any { it !in validDeptIds }) {
                    return CalendarValidationResult(false, "One or more selected departments do not belong to this hospital.")
                }
            }
            CalendarScopeType.EMPLOYEE -> {
                if (input.applicableEmployeeIds.isEmpty()) {
                    return CalendarValidationResult(false, "Select at least one employee for an employee-specific holiday.")
                }
                if (validEmpIds.isNotEmpty() && input.applicableEmployeeIds.any { it !in validEmpIds }) {
                    return CalendarValidationResult(false, "One or more selected employees do not belong to this hospital.")
                }
            }
        }
        val targetLocks = holidayDuplicateLockKeys(
            input.dateIso,
            input.scopeType,
            input.applicableDepartmentIds,
            input.applicableEmployeeIds,
        ).toSet()
        val year = input.dateIso.take(4).toIntOrNull()
        val dup = existingHolidays.firstOrNull { existing ->
            existing.id != excludeHolidayId &&
                existing.hospitalId == hospitalId &&
                existing.isActive() &&
                existing.parsedScope() == input.scopeType &&
                run {
                    val existingLocks = if (existing.recurringYearly && year != null) {
                        val resolvedDate = resolveRecurringDateForYear(existing.dateIso, year)
                        if (resolvedDate != null) {
                            holidayDuplicateLockKeys(
                                resolvedDate,
                                existing.parsedScope(),
                                existing.applicableDepartmentIds,
                                existing.applicableEmployeeIds,
                            )
                        } else emptyList()
                    } else {
                        holidayDuplicateLockKeys(
                            existing.dateIso,
                            existing.parsedScope(),
                            existing.applicableDepartmentIds,
                            existing.applicableEmployeeIds,
                        )
                    }
                    existingLocks.any { it in targetLocks }
                }
        }
        if (dup != null) {
            return CalendarValidationResult(
                false,
                "Duplicate active holiday '${dup.name}' already exists for ${input.dateIso} in the same scope.",
            )
        }
        return CalendarValidationResult(true)
    }

    /** Resolves a recurring yearly holiday's month-day into [targetYear], returning null for non-leap Feb 29. */
    fun resolveRecurringDateForYear(originDateIso: String, targetYear: Int): String? {
        if (!ShiftAssignmentPolicy.isValidIsoDate(originDateIso)) return null
        val monthDay = originDateIso.substring(4) // -MM-dd
        val candidate = String.format(Locale.US, "%04d%s", targetYear, monthDay)
        return if (ShiftAssignmentPolicy.isValidIsoDate(candidate)) candidate else null
    }

    /** Expands active (and optionally inactive) holidays for [year] without duplicating stored records. */
    fun resolveHolidaysForYear(
        holidays: List<HolidayRecord>,
        year: Int,
        includeInactive: Boolean = false,
    ): List<ResolvedHoliday> {
        val out = mutableListOf<ResolvedHoliday>()
        for (h in holidays) {
            if (!includeInactive && !h.isActive()) continue
            val originYear = h.dateIso.take(4).toIntOrNull() ?: continue
            if (h.recurringYearly) {
                val resolved = resolveRecurringDateForYear(h.dateIso, year) ?: continue
                if (year >= originYear) {
                    out += ResolvedHoliday(
                        sourceHoliday = h,
                        effectiveDateIso = resolved,
                        isRecurringInstance = year != originYear,
                    )
                }
            } else if (originYear == year) {
                out += ResolvedHoliday(sourceHoliday = h, effectiveDateIso = h.dateIso, isRecurringInstance = false)
            }
        }
        return out.sortedWith(compareBy({ it.effectiveDateIso }, { it.sourceHoliday.name }))
    }

    fun doesHolidayApplyToEmployee(
        holiday: HolidayRecord,
        employeeId: String?,
        departmentId: String?,
    ): Boolean = when (holiday.parsedScope()) {
        CalendarScopeType.HOSPITAL -> true
        CalendarScopeType.DEPARTMENT -> !departmentId.isNullOrBlank() && holiday.applicableDepartmentIds.contains(departmentId)
        CalendarScopeType.EMPLOYEE -> !employeeId.isNullOrBlank() && holiday.applicableEmployeeIds.contains(employeeId)
    }

    fun filterResolvedHolidays(
        resolved: List<ResolvedHoliday>,
        filter: CalendarFilter,
        employeeDeptMap: Map<String, String> = emptyMap(),
    ): List<ResolvedHoliday> {
        val q = filter.searchQuery.trim().lowercase(Locale.ROOT)
        return resolved.filter { rh ->
            val h = rh.sourceHoliday
            val matchesQuery = q.isEmpty() ||
                h.name.lowercase(Locale.ROOT).contains(q) ||
                h.description.lowercase(Locale.ROOT).contains(q) ||
                rh.effectiveDateIso.contains(q)
            val matchesType = filter.holidayType == null || h.parsedType() == filter.holidayType
            val matchesStatus = !filter.activeOnly || h.isActive()
            val matchesScope = when {
                !filter.employeeId.isNullOrBlank() ->
                    doesHolidayApplyToEmployee(h, filter.employeeId, employeeDeptMap[filter.employeeId])
                !filter.departmentId.isNullOrBlank() ->
                    h.parsedScope() == CalendarScopeType.HOSPITAL ||
                        (h.parsedScope() == CalendarScopeType.DEPARTMENT && h.applicableDepartmentIds.contains(filter.departmentId))
                else -> true
            }
            matchesQuery && matchesType && matchesStatus && matchesScope
        }
    }

    fun validateWeeklyOffPolicy(
        input: WeeklyOffPolicyFormInput,
        validDeptIds: Set<String> = emptySet(),
        validEmpIds: Set<String> = emptySet(),
    ): CalendarValidationResult {
        val name = input.name.trim()
        if (name.length < 2 || name.length > 100) {
            return CalendarValidationResult(false, "Policy name must be between 2 and 100 characters.")
        }
        if (input.weeklyOffDays.isEmpty()) {
            return CalendarValidationResult(false, "Select at least one weekly-off weekday.")
        }
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.effectiveFromIso)) {
            return CalendarValidationResult(false, "Enter a valid Effective From date (YYYY-MM-DD).")
        }
        val toIso = input.effectiveToIso.trim()
        if (toIso.isNotEmpty()) {
            if (!ShiftAssignmentPolicy.isValidIsoDate(toIso)) {
                return CalendarValidationResult(false, "Enter a valid Effective To date (YYYY-MM-DD).")
            }
            if (toIso < input.effectiveFromIso.trim()) {
                return CalendarValidationResult(false, "Effective To date cannot precede Effective From date.")
            }
        }
        when (input.scopeType) {
            CalendarScopeType.HOSPITAL -> Unit
            CalendarScopeType.DEPARTMENT -> {
                if (input.departmentId.isNullOrBlank()) return CalendarValidationResult(false, "Select a department.")
                if (validDeptIds.isNotEmpty() && input.departmentId !in validDeptIds) {
                    return CalendarValidationResult(false, "Selected department does not belong to this hospital.")
                }
            }
            CalendarScopeType.EMPLOYEE -> {
                if (input.employeeId.isNullOrBlank()) return CalendarValidationResult(false, "Select an employee.")
                if (validEmpIds.isNotEmpty() && input.employeeId !in validEmpIds) {
                    return CalendarValidationResult(false, "Selected employee does not belong to this hospital.")
                }
            }
        }
        return CalendarValidationResult(true)
    }

    fun validateRotationPattern(
        input: RotationPatternFormInput,
        validDeptIds: Set<String> = emptySet(),
        validEmpIds: Set<String> = emptySet(),
    ): CalendarValidationResult {
        if (input.name.trim().length < 2 || input.name.trim().length > 100) {
            return CalendarValidationResult(false, "Rotation name must be between 2 and 100 characters.")
        }
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.effectiveFromIso)) {
            return CalendarValidationResult(false, "Enter a valid Effective From date (YYYY-MM-DD).")
        }
        val toIso = input.effectiveToIso.trim()
        if (toIso.isNotEmpty()) {
            if (!ShiftAssignmentPolicy.isValidIsoDate(toIso)) {
                return CalendarValidationResult(false, "Enter a valid Effective To date (YYYY-MM-DD).")
            }
            if (toIso < input.effectiveFromIso.trim()) {
                return CalendarValidationResult(false, "Effective To date cannot precede Effective From date.")
            }
        }
        if (input.cycleType == RotationCycleType.CUSTOM && input.customCycleDays !in 1..90) {
            return CalendarValidationResult(false, "Custom rotation cycle length must be between 1 and 90 days.")
        }
        if (input.slotOffDays.isEmpty() || input.slotOffDays.any { it.isEmpty() }) {
            return CalendarValidationResult(false, "Every rotation cycle slot must have at least one weekly-off day.")
        }
        if (input.scopeType == CalendarScopeType.DEPARTMENT && input.applicableDepartmentIds.isEmpty()) {
            return CalendarValidationResult(false, "Select at least one department for this rotation.")
        }
        if (input.scopeType == CalendarScopeType.DEPARTMENT && validDeptIds.isNotEmpty() &&
            input.applicableDepartmentIds.any { it !in validDeptIds }
        ) {
            return CalendarValidationResult(false, "Selected department does not belong to this hospital.")
        }
        if (input.scopeType == CalendarScopeType.EMPLOYEE && input.applicableEmployeeIds.isEmpty()) {
            return CalendarValidationResult(false, "Select at least one employee for this rotation.")
        }
        if (input.scopeType == CalendarScopeType.EMPLOYEE && validEmpIds.isNotEmpty() &&
            input.applicableEmployeeIds.any { it !in validEmpIds }
        ) {
            return CalendarValidationResult(false, "Selected employee does not belong to this hospital.")
        }
        return CalendarValidationResult(true)
    }

    fun validateException(
        input: WeeklyOffExceptionFormInput,
        employee: Employee?,
        hospitalId: String,
    ): CalendarValidationResult {
        if (employee == null) return CalendarValidationResult(false, "Select a valid employee.")
        if (employee.hospitalId.isNotBlank() && employee.hospitalId != hospitalId) {
            return CalendarValidationResult(false, "Cross-hospital exception is not allowed.")
        }
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.effectiveDateIso)) {
            return CalendarValidationResult(false, "Enter a valid effective date (YYYY-MM-DD).")
        }
        if (input.revisedWeeklyOffDays.isEmpty()) {
            return CalendarValidationResult(false, "Select at least one revised weekly-off day.")
        }
        if (input.reason.trim().length < 3 || input.reason.trim().length > 240) {
            return CalendarValidationResult(false, "Provide a reason (3–240 characters).")
        }
        return CalendarValidationResult(true)
    }

    /** Deterministic date-based calculation of weekly-off weekdays for a [RotationPattern] on [dateIso]. */
    fun resolveRotationOffDays(pattern: RotationPattern, dateIso: String): List<WeekdayOption>? {
        if (!pattern.isActive()) return null
        if (!isDateInEffectiveRange(dateIso, pattern.effectiveFromIso, pattern.effectiveToIso)) return null
        val slots = pattern.parsedSlots()
        if (slots.isEmpty()) return null
        val dayDiff = daysBetween(pattern.effectiveFromIso, dateIso) ?: return null
        if (dayDiff < 0) return null
        val slotIndex = when (pattern.parsedCycle()) {
            RotationCycleType.WEEKLY -> 0
            RotationCycleType.EVERY_TWO_WEEKS -> ((dayDiff / 7L) % slots.size.toLong()).toInt()
            RotationCycleType.MONTHLY -> {
                val monthDiff = monthsBetween(pattern.effectiveFromIso, dateIso) ?: return null
                if (monthDiff < 0) return null
                monthDiff % slots.size
            }
            RotationCycleType.CUSTOM -> {
                val step = pattern.customCycleDays.coerceAtLeast(1).toLong()
                ((dayDiff / step) % slots.size.toLong()).toInt()
            }
        }
        return slots[slotIndex.coerceIn(0, slots.lastIndex)]
    }

    fun isDateInEffectiveRange(dateIso: String, fromIso: String, toIso: String?): Boolean {
        if (dateIso < fromIso) return false
        val end = toIso?.trim().orEmpty()
        return end.isEmpty() || dateIso <= end
    }

    /**
     * Resolves effective weekly-off weekdays and human-readable source label for `(employeeId, deptId, dateIso)`.
     * Precedence: Exception > Rotation Pattern > Employee Policy > Department Policy > Hospital Policy.
     */
    fun resolveWeeklyOffForEmployeeOnDate(
        employeeId: String,
        departmentId: String?,
        dateIso: String,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
    ): Pair<List<WeekdayOption>, String> {
        val ex = exceptions
            .filter { it.employeeId == employeeId && it.effectiveDateIso == dateIso }
            .maxByOrNull { it.createdAt?.seconds ?: 0L }
        if (ex != null) {
            return ex.parsedRevisedDays() to "Exception (${ex.effectiveDateIso})"
        }

        val matchingRotation = rotations
            .filter { it.isActive() && isDateInEffectiveRange(dateIso, it.effectiveFromIso, it.effectiveToIso) }
            .firstOrNull { r ->
                when (r.parsedScope()) {
                    CalendarScopeType.HOSPITAL -> true
                    CalendarScopeType.DEPARTMENT -> !departmentId.isNullOrBlank() && r.applicableDepartmentIds.contains(departmentId)
                    CalendarScopeType.EMPLOYEE -> r.applicableEmployeeIds.contains(employeeId)
                }
            }
        if (matchingRotation != null) {
            val days = resolveRotationOffDays(matchingRotation, dateIso)
            if (!days.isNullOrEmpty()) {
                return days to "Rotation: ${matchingRotation.name}"
            }
        }

        val activePolicies = policies
            .filter { it.isActive() && isDateInEffectiveRange(dateIso, it.effectiveFromIso, it.effectiveToIso) }
            .sortedByDescending { it.effectiveFromIso }

        val empPolicy = activePolicies.firstOrNull {
            it.parsedScope() == CalendarScopeType.EMPLOYEE && it.employeeId == employeeId
        }
        if (empPolicy != null) return empPolicy.parsedDays() to "Employee Policy: ${empPolicy.name}"

        val deptPolicy = activePolicies.firstOrNull {
            it.parsedScope() == CalendarScopeType.DEPARTMENT && !departmentId.isNullOrBlank() && it.departmentId == departmentId
        }
        if (deptPolicy != null) return deptPolicy.parsedDays() to "Department Policy: ${deptPolicy.name}"

        val hospPolicy = activePolicies.firstOrNull { it.parsedScope() == CalendarScopeType.HOSPITAL }
        if (hospPolicy != null) return hospPolicy.parsedDays() to "Hospital Policy: ${hospPolicy.name}"

        return emptyList<WeekdayOption>() to "Not Configured"
    }

    fun isWeeklyOffOnDate(
        employeeId: String,
        departmentId: String?,
        dateIso: String,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
    ): Pair<Boolean, String?> {
        val wd = weekdayOfDate(dateIso) ?: return false to null
        val (days, source) = resolveWeeklyOffForEmployeeOnDate(employeeId, departmentId, dateIso, policies, rotations, exceptions)
        return if (wd in days) true to "$source (${wd.label})" else false to null
    }

    /**
     * Read-only Phase 12 integration: detects conflicts where an ACTIVE shift assignment overlaps
     * a holiday or weekly off. Never alters, cancels, or deletes shift assignments.
     */
    fun detectShiftConflicts(
        assignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
    ): List<ShiftCalendarConflict> {
        val conflicts = mutableListOf<ShiftCalendarConflict>()
        val resolvedByYear = mutableMapOf<Int, List<ResolvedHoliday>>()

        for (a in assignments) {
            if (!a.isActive()) continue
            val dates = ShiftAssignmentPolicy.expandDateRange(a.startDateIso, a.endDateIso, MAX_CONFLICT_SCAN_DAYS)
                ?: continue
            for (d in dates) {
                val yr = d.take(4).toIntOrNull() ?: continue
                val yearHols = resolvedByYear.getOrPut(yr) { resolveHolidaysForYear(holidays, yr) }
                val holMatch = yearHols.firstOrNull { rh ->
                    rh.effectiveDateIso == d && doesHolidayApplyToEmployee(rh.sourceHoliday, a.employeeId, a.departmentId)
                }
                val (isOff, offReason) = isWeeklyOffOnDate(a.employeeId, a.departmentId, d, policies, rotations, exceptions)
                if (holMatch != null || isOff) {
                    val kind = when {
                        holMatch != null && isOff -> ConflictKind.BOTH
                        holMatch != null -> ConflictKind.HOLIDAY
                        else -> ConflictKind.WEEKLY_OFF
                    }
                    val detailParts = buildList {
                        if (holMatch != null) add("${holMatch.sourceHoliday.name} (${holMatch.sourceHoliday.parsedType().label})")
                        if (isOff && offReason != null) add(offReason)
                    }
                    conflicts += ShiftCalendarConflict(
                        assignmentId = a.id,
                        employeeId = a.employeeId,
                        employeeCode = a.employeeCode,
                        employeeName = a.employeeName,
                        shiftCode = a.shiftCode,
                        shiftName = a.shiftName,
                        dateIso = d,
                        kind = kind,
                        details = detailParts.joinToString(" · "),
                    )
                }
            }
        }
        return conflicts.sortedWith(compareBy({ it.dateIso }, { it.employeeName }))
    }

    fun buildEmployeeCalendarSummary(
        employeeId: String,
        departmentId: String?,
        todayIso: String,
        year: Int,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
    ): EmployeeCalendarSummary {
        val yearHols = resolveHolidaysForYear(holidays, year).filter {
            doesHolidayApplyToEmployee(it.sourceHoliday, employeeId, departmentId)
        }
        val upcoming = resolveHolidaysForYear(holidays, todayIso.take(4).toIntOrNull() ?: year)
            .filter { it.effectiveDateIso >= todayIso && doesHolidayApplyToEmployee(it.sourceHoliday, employeeId, departmentId) }
        val (offDays, source) = resolveWeeklyOffForEmployeeOnDate(
            employeeId, departmentId, todayIso, policies, rotations, exceptions,
        )
        return EmployeeCalendarSummary(
            upcomingHolidays = upcoming.take(20),
            yearHolidays = yearHols,
            activeWeeklyOffDays = offDays,
            weeklyOffSourceLabel = source,
            activePolicies = policies.filter {
                it.isActive() && when (it.parsedScope()) {
                    CalendarScopeType.HOSPITAL -> true
                    CalendarScopeType.DEPARTMENT -> !departmentId.isNullOrBlank() && it.departmentId == departmentId
                    CalendarScopeType.EMPLOYEE -> it.employeeId == employeeId
                }
            },
            activeRotations = rotations.filter {
                it.isActive() && when (it.parsedScope()) {
                    CalendarScopeType.HOSPITAL -> true
                    CalendarScopeType.DEPARTMENT -> !departmentId.isNullOrBlank() && it.applicableDepartmentIds.contains(departmentId)
                    CalendarScopeType.EMPLOYEE -> it.applicableEmployeeIds.contains(employeeId)
                }
            },
            exceptionHistory = exceptions.filter { it.employeeId == employeeId }.sortedByDescending { it.effectiveDateIso },
        )
    }

    fun canManageCalendar(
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
        permission = HrPermissionKey.HOLIDAY_CALENDAR_MGMT,
        hrAccountActive = hrAccountActive,
    )

    fun monthDatesFor(year: Int, monthIndexZeroBased: Int): List<String> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, monthIndexZeroBased, 1, 0, 0, 0)
        }
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        return (1..days).map {
            val iso = ShiftAssignmentPolicy.formatCalendarIso(cal)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            iso
        }
    }

    fun summarizeHoliday(h: HolidayRecord): String =
        "${h.name} (${h.parsedType().label}) | ${h.dateIso} | ${if (h.paid) "Paid" else "Unpaid"}" +
            "${if (h.recurringYearly) " [Yearly]" else ""} | ${h.status}"

    fun summarizePolicy(p: WeeklyOffPolicy): String =
        "${p.name} | ${p.parsedScope().label} | Off: ${p.parsedDays().joinToString(",") { it.shortLabel }} | ${p.effectiveFromIso}..${p.effectiveToIso ?: "Open"} | ${p.status}"

    fun summarizeRotation(r: RotationPattern): String =
        "${r.name} | ${r.parsedCycle().label} | ${r.effectiveFromIso}..${r.effectiveToIso ?: "Open"} | ${r.status}"
}
