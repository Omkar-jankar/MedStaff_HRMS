package com.example.domain.usecase

import com.example.models.Employee
import com.example.models.EmployeeShiftScheduleSummary
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.PlatformAuditEventType
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFilter
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentStatus
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class ShiftAssignmentValidationResult(
    val isValid: Boolean,
    val error: String? = null,
    val expandedDates: List<String> = emptyList(),
)

/**
 * Pure domain validation, overlap detection, calendar expansion, RBAC, and reporting policy
 * for Phase 12 Flexible Shift Assignment.
 *
 * Key invariants:
 * - API-24 safe date math (Calendar/SimpleDateFormat, no java.time dependency).
 * - Strict ISO `yyyy-MM-dd` date validation.
 * - Single assignment span capped at 62 days so every covered date gets a transactional
 *   `shiftSlotLocks/{empId}_{dateIso}` lock preventing concurrent duplicates/overlaps.
 * - Reuses existing Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT` (`shiftRosterMgmt`) without auto-granting.
 * - Never allows assignment to inactive employees, inactive shifts, or cross-hospital entities.
 * - Preserves overnight shift metadata snapshot (`overnight`, start/end HH:mm, breaks).
 */
object ShiftAssignmentPolicy {

    const val MAX_ASSIGNMENT_SPAN_DAYS = 62
    private val ISO_DATE_REGEX = Regex("^\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])$")

    fun isValidIsoDate(raw: String?): Boolean {
        val clean = raw?.trim().orEmpty()
        if (!ISO_DATE_REGEX.matches(clean)) return false
        return parseIsoDateToCalendar(clean) != null
    }

    fun parseIsoDateToCalendar(iso: String): Calendar? {
        val clean = iso.trim()
        if (!ISO_DATE_REGEX.matches(clean)) return null
        val parts = clean.split("-")
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(y, m - 1, d, 0, 0, 0)
        }
        return runCatching {
            cal.timeInMillis
            cal
        }.getOrNull()
    }

    fun formatCalendarIso(cal: Calendar): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH),
    )

    fun addDays(isoDate: String, days: Int): String? {
        val cal = parseIsoDateToCalendar(isoDate) ?: return null
        cal.add(Calendar.DAY_OF_MONTH, days)
        return formatCalendarIso(cal)
    }

    /**
     * Expands inclusive ISO date range `[startIso, endIso]` into ordered list of `yyyy-MM-dd` strings.
     * Returns null if invalid dates, `end < start`, or span exceeds [maxDays].
     */
    fun expandDateRange(
        startIso: String,
        endIso: String,
        maxDays: Int = MAX_ASSIGNMENT_SPAN_DAYS,
    ): List<String>? {
        val startCal = parseIsoDateToCalendar(startIso) ?: return null
        val endCal = parseIsoDateToCalendar(endIso) ?: return null
        if (endCal.before(startCal)) return null
        val result = mutableListOf<String>()
        val cursor = startCal.clone() as Calendar
        while (!cursor.after(endCal)) {
            result += formatCalendarIso(cursor)
            if (result.size > maxDays) return null
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
        return result
    }

    fun slotLockKey(employeeId: String, dateIso: String): String =
        "${employeeId.trim()}_${dateIso.trim()}"

    fun datesOverlap(startA: String, endA: String, startB: String, endB: String): Boolean =
        startA <= endB && startB <= endA

    /** Returns true if [assignment] conflicts with `[startIso, endIso]` for the same employee. */
    fun hasOverlappingActiveAssignment(
        employeeId: String,
        startIso: String,
        endIso: String,
        existingAssignments: List<ShiftAssignment>,
        excludeAssignmentId: String? = null,
    ): ShiftAssignment? = existingAssignments.firstOrNull { existing ->
        existing.id != excludeAssignmentId &&
            existing.employeeId == employeeId &&
            existing.isActive() &&
            datesOverlap(startIso, endIso, existing.startDateIso, existing.endDateIso)
    }

    fun resolveEndDateForType(startDateIso: String, type: ShiftAssignmentType, explicitEndIso: String): String {
        val cleanEnd = explicitEndIso.trim()
        if (cleanEnd.isNotEmpty()) return cleanEnd
        return when (type) {
            ShiftAssignmentType.DAILY -> startDateIso.trim()
            ShiftAssignmentType.WEEKLY -> addDays(startDateIso, 6) ?: startDateIso.trim()
            ShiftAssignmentType.MONTHLY -> {
                val cal = parseIsoDateToCalendar(startDateIso) ?: return startDateIso.trim()
                val lastDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                cal.set(Calendar.DAY_OF_MONTH, lastDay)
                formatCalendarIso(cal)
            }
        }
    }

    fun validateAssignment(
        hospitalId: String,
        input: ShiftAssignmentFormInput,
        employee: Employee?,
        shift: ShiftDefinition?,
        existingAssignments: List<ShiftAssignment> = emptyList(),
        excludeAssignmentId: String? = null,
        todayIso: String? = null,
    ): ShiftAssignmentValidationResult {
        if (employee == null) {
            return ShiftAssignmentValidationResult(false, "Selected employee was not found in this hospital.")
        }
        if (employee.hospitalId.isNotBlank() && employee.hospitalId != hospitalId) {
            return ShiftAssignmentValidationResult(false, "Cross-hospital employee assignment is not allowed.")
        }
        if (!employee.isRecordActive()) {
            return ShiftAssignmentValidationResult(false, "Cannot assign a shift to an inactive employee (${employee.employeeCode}).")
        }

        if (shift == null) {
            return ShiftAssignmentValidationResult(false, "Selected shift was not found in this hospital.")
        }
        if (shift.hospitalId.isNotBlank() && shift.hospitalId != hospitalId) {
            return ShiftAssignmentValidationResult(false, "Cross-hospital shift assignment is not allowed.")
        }
        if (!shift.active) {
            return ShiftAssignmentValidationResult(false, "Cannot assign an inactive shift (${shift.shiftCode}).")
        }

        val startIso = input.startDateIso.trim()
        val endIso = resolveEndDateForType(startIso, input.assignmentType, input.endDateIso)
        if (!isValidIsoDate(startIso) || !isValidIsoDate(endIso)) {
            return ShiftAssignmentValidationResult(false, "Enter valid dates in YYYY-MM-DD format.")
        }
        if (endIso < startIso) {
            return ShiftAssignmentValidationResult(false, "End date cannot be earlier than start date.")
        }
        if (input.assignmentType == ShiftAssignmentType.DAILY && startIso != endIso) {
            return ShiftAssignmentValidationResult(false, "Daily assignment must have identical start and end dates.")
        }
        val dates = expandDateRange(startIso, endIso)
            ?: return ShiftAssignmentValidationResult(
                false,
                "Assignment span cannot exceed $MAX_ASSIGNMENT_SPAN_DAYS days per record.",
            )
        if (todayIso != null && endIso < todayIso) {
            return ShiftAssignmentValidationResult(false, "Cannot create an active assignment completely in the past.")
        }
        if (input.notes.trim().length > 300) {
            return ShiftAssignmentValidationResult(false, "Notes must not exceed 300 characters.")
        }

        val conflict = hasOverlappingActiveAssignment(
            employeeId = employee.id,
            startIso = startIso,
            endIso = endIso,
            existingAssignments = existingAssignments,
            excludeAssignmentId = excludeAssignmentId,
        )
        if (conflict != null) {
            return ShiftAssignmentValidationResult(
                false,
                "Overlaps existing active shift ${conflict.shiftCode} (${conflict.startDateIso} to ${conflict.endDateIso}).",
            )
        }
        return ShiftAssignmentValidationResult(true, null, dates)
    }

    /** Reuses existing Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT`. Never auto-grants permissions. */
    fun canManageAssignments(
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
        permission = HrPermissionKey.SHIFT_ROSTER_MGMT,
        hrAccountActive = hrAccountActive,
    )

    fun summarizeAssignment(a: ShiftAssignment): String =
        "${a.shiftCode} (${a.shiftName}) | ${a.startTimeLocal}–${a.endTimeLocal}" +
            "${if (a.overnight) " [Overnight]" else ""} | ${a.startDateIso} to ${a.endDateIso} | ${a.status}"

    fun summarizeShift(shift: ShiftDefinition, startIso: String, endIso: String, status: ShiftAssignmentStatus): String =
        "${shift.shiftCode} (${shift.name}) | ${shift.startTimeLocal}–${shift.endTimeLocal}" +
            "${if (shift.overnight) " [Overnight]" else ""} | $startIso to $endIso | ${status.name}"

    fun classifyUpdateEvent(previous: ShiftAssignment, newShiftId: String): PlatformAuditEventType =
        if (previous.shiftId != newShiftId) PlatformAuditEventType.SHIFT_ASSIGNMENT_REASSIGNED
        else PlatformAuditEventType.SHIFT_ASSIGNMENT_UPDATED

    fun filterAssignments(
        assignments: List<ShiftAssignment>,
        filter: ShiftAssignmentFilter,
    ): List<ShiftAssignment> {
        val q = filter.searchQuery.trim().lowercase(Locale.ROOT)
        return assignments.filter { a ->
            val matchesQuery = q.isEmpty() ||
                a.employeeName.lowercase(Locale.ROOT).contains(q) ||
                a.employeeCode.lowercase(Locale.ROOT).contains(q) ||
                a.shiftName.lowercase(Locale.ROOT).contains(q) ||
                a.shiftCode.lowercase(Locale.ROOT).contains(q)
            val matchesDept = filter.departmentId.isNullOrBlank() || a.departmentId == filter.departmentId
            val matchesShift = filter.shiftId.isNullOrBlank() || a.shiftId == filter.shiftId
            val matchesEmp = filter.employeeId.isNullOrBlank() || a.employeeId == filter.employeeId
            val matchesStatus = filter.status == null || a.parsedStatus() == filter.status
            matchesQuery && matchesDept && matchesShift && matchesEmp && matchesStatus
        }
    }

    fun buildEmployeeScheduleSummary(
        assignments: List<ShiftAssignment>,
        todayIso: String,
    ): EmployeeShiftScheduleSummary {
        val weekEndIso = addDays(todayIso, 6) ?: todayIso
        val monthEndIso = addDays(todayIso, 29) ?: todayIso
        val active = assignments.filter { it.isActive() }.sortedBy { it.startDateIso }
        return EmployeeShiftScheduleSummary(
            todayAssignments = active.filter { it.startDateIso <= todayIso && it.endDateIso >= todayIso },
            upcomingAssignments = active.filter { it.startDateIso > todayIso },
            weeklyAssignments = active.filter { datesOverlap(it.startDateIso, it.endDateIso, todayIso, weekEndIso) },
            monthlyAssignments = active.filter { datesOverlap(it.startDateIso, it.endDateIso, todayIso, monthEndIso) },
            historyAssignments = assignments.sortedByDescending { it.startDateIso },
        )
    }

    /** Returns ISO week dates (Mon..Sun) containing [anchorIso]. */
    fun weekDatesContaining(anchorIso: String): List<String> {
        val cal = parseIsoDateToCalendar(anchorIso) ?: return listOf(anchorIso)
        val dow = cal.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
        val diffToMon = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
        cal.add(Calendar.DAY_OF_MONTH, diffToMon)
        return (0..6).map {
            val iso = formatCalendarIso(cal)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            iso
        }
    }

    /** Returns all ISO dates in the calendar month containing [anchorIso]. */
    fun monthDatesContaining(anchorIso: String): List<String> {
        val cal = parseIsoDateToCalendar(anchorIso) ?: return listOf(anchorIso)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        return (1..daysInMonth).map {
            val iso = formatCalendarIso(cal)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            iso
        }
    }

    fun assignmentsOnDate(assignments: List<ShiftAssignment>, dateIso: String): List<ShiftAssignment> =
        assignments.filter { it.startDateIso <= dateIso && it.endDateIso >= dateIso }
            .sortedWith(compareBy({ !it.isActive() }, { it.startTimeLocal }, { it.employeeName }))

    /** Computes actual end date label accounting for overnight shifts crossing midnight. */
    fun effectiveShiftWindowLabel(a: ShiftAssignment): String =
        if (a.overnight) "${a.startTimeLocal} – ${a.endTimeLocal} (+1d)"
        else "${a.startTimeLocal} – ${a.endTimeLocal}"
}
