package com.example.domain.usecase

import com.example.models.BulkDutyPreviewItem
import com.example.models.CalendarScopeType
import com.example.models.ConflictReviewDecision
import com.example.models.Department
import com.example.models.DutyConflictType
import com.example.models.DutyEntryStatus
import com.example.models.DutyPublishValidationSummary
import com.example.models.DutyRoster
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterFilter
import com.example.models.DutyRosterFormInput
import com.example.models.DutyRosterStatsSummary
import com.example.models.DutyRosterStatus
import com.example.models.Employee
import com.example.models.EmployeeDutyRosterSummary
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.LeaveAvailabilityStatus
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.util.Calendar
import java.util.Locale

data class DutyRosterValidationResult(
    val isValid: Boolean,
    val error: String? = null,
)

data class DutyConflictEvaluation(
    val type: DutyConflictType,
    val details: String? = null,
    val holidayName: String? = null,
    val weeklyOffDetail: String? = null,
) {
    val hasConflict: Boolean get() = type != DutyConflictType.NONE
}

/**
 * Pure domain logic for Phase 14 Monthly Duty Roster Management.
 *
 * Strictly reuses:
 * - Phase 11 `ShiftDefinition`
 * - Phase 12 `ShiftAssignmentPolicy` & `HrPermissionKey.SHIFT_ROSTER_MGMT` (no auto-grant)
 * - Phase 13 `CalendarOffPolicy` (holiday, weekly off, rotation, exception evaluation)
 * - API-24 safe `java.util.Calendar` date math (zero `java.time` dependencies).
 * - Never fabricates leave records: availability is flagged `NOT_VERIFIED`.
 */
object DutyRosterPolicy {

    const val ALL_DEPARTMENTS_KEY = "ALL"

    /** Deterministic uniqueness lock key preventing duplicate active published rosters per dept/month/year. */
    fun rosterLockKey(departmentId: String?, year: Int, month: Int): String {
        val dept = departmentId?.trim()?.takeIf { it.isNotEmpty() } ?: ALL_DEPARTMENTS_KEY
        val safeDept = dept.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        return String.format(Locale.US, "%s_%04d_%02d", safeDept, year, month)
    }

    /** Reuses existing Phase 6/11/12 `HrPermissionKey.SHIFT_ROSTER_MGMT`. Never auto-grants. */
    fun canManageRosters(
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

    fun validateRosterForm(
        input: DutyRosterFormInput,
        existingRosters: List<DutyRoster>,
        editingRosterId: String? = null,
        validDepartmentIds: Set<String> = emptySet(),
    ): DutyRosterValidationResult {
        val name = input.name.trim()
        if (name.length < 3 || name.length > 100) {
            return DutyRosterValidationResult(false, "Roster name must be between 3 and 100 characters.")
        }
        if (input.rosterMonth !in 1..12) {
            return DutyRosterValidationResult(false, "Roster month must be between 1 and 12.")
        }
        if (input.rosterYear !in 2020..2099) {
            return DutyRosterValidationResult(false, "Roster year must be between 2020 and 2099.")
        }
        val deptId = input.departmentId?.trim()?.takeIf { it.isNotEmpty() }
        if (deptId != null && validDepartmentIds.isNotEmpty() && deptId !in validDepartmentIds) {
            return DutyRosterValidationResult(false, "Selected department does not belong to this hospital.")
        }
        if (input.notes.trim().length > 400) {
            return DutyRosterValidationResult(false, "Notes must not exceed 400 characters.")
        }

        val duplicate = existingRosters.firstOrNull { r ->
            r.id != editingRosterId &&
                !r.isArchived() &&
                r.rosterYear == input.rosterYear &&
                r.rosterMonth == input.rosterMonth &&
                normalizeDeptKey(r.departmentId) == normalizeDeptKey(deptId)
        }
        if (duplicate != null) {
            return DutyRosterValidationResult(
                false,
                "An active ${duplicate.parsedStatus().label.lowercase(Locale.ROOT)} roster already exists for this department and month.",
            )
        }
        return DutyRosterValidationResult(true)
    }

    fun isDateInRosterPeriod(dateIso: String, year: Int, month: Int): Boolean {
        if (!ShiftAssignmentPolicy.isValidIsoDate(dateIso)) return false
        val expectedPrefix = String.format(Locale.US, "%04d-%02d-", year, month)
        return dateIso.startsWith(expectedPrefix)
    }

    fun monthDates(year: Int, month: Int): List<String> {
        val anchor = String.format(Locale.US, "%04d-%02d-01", year, month)
        return ShiftAssignmentPolicy.monthDatesContaining(anchor)
    }

    fun monthDisplayName(month: Int): String = when (month) {
        1 -> "January"; 2 -> "February"; 3 -> "March"; 4 -> "April"
        5 -> "May"; 6 -> "June"; 7 -> "July"; 8 -> "August"
        9 -> "September"; 10 -> "October"; 11 -> "November"; 12 -> "December"
        else -> "Month $month"
    }

    /** Evaluates Phase 13 holidays, weekly-off policies, rotations, and exceptions for `(employee, dateIso)`. */
    fun evaluateCalendarConflict(
        employeeId: String,
        departmentId: String?,
        dateIso: String,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
    ): DutyConflictEvaluation {
        val year = dateIso.take(4).toIntOrNull()
        val holMatch = if (year != null) {
            CalendarOffPolicy.resolveHolidaysForYear(holidays, year).firstOrNull { rh ->
                rh.effectiveDateIso == dateIso &&
                    CalendarOffPolicy.doesHolidayApplyToEmployee(rh.sourceHoliday, employeeId, departmentId)
            }
        } else null

        val (isOff, offDetail) = CalendarOffPolicy.isWeeklyOffOnDate(
            employeeId = employeeId,
            departmentId = departmentId,
            dateIso = dateIso,
            policies = policies,
            rotations = rotations,
            exceptions = exceptions,
        )

        val holidayType = holMatch?.let { rh ->
            val h = rh.sourceHoliday
            if (h.parsedScope() == CalendarScopeType.EMPLOYEE) {
                DutyConflictType.EMPLOYEE_HOLIDAY
            } else {
                when (h.parsedType()) {
                    HolidayType.NATIONAL -> DutyConflictType.NATIONAL_HOLIDAY
                    HolidayType.FESTIVAL -> DutyConflictType.FESTIVAL_HOLIDAY
                    HolidayType.HOSPITAL -> DutyConflictType.HOSPITAL_HOLIDAY
                    HolidayType.OPTIONAL -> DutyConflictType.OPTIONAL_HOLIDAY
                    HolidayType.CUSTOM -> DutyConflictType.CUSTOM_HOLIDAY
                }
            }
        }

        val finalType = when {
            holidayType != null && isOff -> DutyConflictType.MULTIPLE
            holidayType != null -> holidayType
            isOff -> DutyConflictType.WEEKLY_OFF
            else -> DutyConflictType.NONE
        }
        val details = buildList {
            if (holMatch != null) add("${holMatch.sourceHoliday.name} (${holMatch.sourceHoliday.parsedType().label})")
            if (!offDetail.isNullOrBlank()) add(offDetail)
        }.joinToString(" & ").ifBlank { null }

        return DutyConflictEvaluation(
            type = finalType,
            details = details,
            holidayName = holMatch?.sourceHoliday?.name,
            weeklyOffDetail = offDetail,
        )
    }

    /** Detects shift time-window overlap on adjacent days accounting for overnight shifts crossing midnight. */
    fun doShiftsOverlapOnDates(
        dateA: String,
        startA: String,
        endA: String,
        overnightA: Boolean,
        dateB: String,
        startB: String,
        endB: String,
        overnightB: Boolean,
    ): Boolean {
        val windowA = toEpochMinutesRange(dateA, startA, endA, overnightA) ?: return dateA == dateB
        val windowB = toEpochMinutesRange(dateB, startB, endB, overnightB) ?: return dateA == dateB
        return windowA.first < windowB.second && windowB.first < windowA.second
    }

    private fun toEpochMinutesRange(
        dateIso: String,
        startHHmm: String,
        endHHmm: String,
        overnight: Boolean,
    ): Pair<Long, Long>? {
        val cal = ShiftAssignmentPolicy.parseIsoDateToCalendar(dateIso) ?: return null
        val sMin = parseMinutes(startHHmm) ?: return null
        val eMin = parseMinutes(endHHmm) ?: return null
        val dayEpochMin = cal.timeInMillis / 60_000L
        val start = dayEpochMin + sMin
        val end = dayEpochMin + eMin + if (overnight || eMin <= sMin) 1440L else 0L
        return start to end
    }

    private fun parseMinutes(hhmm: String): Long? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60L + m
    }

    /**
     * Builds preview validation items for Bulk Duty Scheduling.
     * Validates each employee/date independently without mutating records.
     */
    fun buildBulkPreview(
        hospitalId: String,
        roster: DutyRoster,
        employees: List<Employee>,
        departmentsById: Map<String, Department>,
        shift: ShiftDefinition?,
        dates: List<String>,
        existingAssignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        todayIso: String? = null,
    ): List<BulkDutyPreviewItem> {
        val preview = mutableListOf<BulkDutyPreviewItem>()
        for (emp in employees) {
            val deptName = departmentsById[emp.departmentId]?.name
            for (dateIso in dates.distinct().sorted()) {
                val conflict = evaluateCalendarConflict(
                    employeeId = emp.id,
                    departmentId = emp.departmentId,
                    dateIso = dateIso,
                    holidays = holidays,
                    policies = policies,
                    rotations = rotations,
                    exceptions = exceptions,
                )
                val error = validateSingleCandidate(
                    hospitalId = hospitalId,
                    roster = roster,
                    employee = emp,
                    shift = shift,
                    dateIso = dateIso,
                    existingAssignments = existingAssignments,
                    todayIso = todayIso,
                )
                preview += BulkDutyPreviewItem(
                    employeeId = emp.id,
                    employeeCode = emp.employeeCode,
                    employeeName = emp.fullName,
                    departmentId = emp.departmentId.ifBlank { null },
                    departmentName = deptName,
                    dutyDateIso = dateIso,
                    valid = error == null,
                    errorReason = error,
                    conflictType = conflict.type,
                    conflictDetails = conflict.details,
                    leaveAvailability = LeaveAvailabilityStatus.NOT_VERIFIED,
                )
            }
        }
        return preview
    }

    fun validateSingleCandidate(
        hospitalId: String,
        roster: DutyRoster,
        employee: Employee?,
        shift: ShiftDefinition?,
        dateIso: String,
        existingAssignments: List<ShiftAssignment>,
        todayIso: String? = null,
    ): String? {
        if (employee == null) return "Employee not found in this hospital."
        if (employee.hospitalId.isNotBlank() && employee.hospitalId != hospitalId) {
            return "Cross-hospital employee is not allowed."
        }
        if (!employee.isRecordActive()) return "Employee ${employee.employeeCode} is inactive."
        if (!roster.departmentId.isNullOrBlank() && employee.departmentId != roster.departmentId) {
            return "Employee does not belong to roster department."
        }
        if (shift == null) return "Shift not found in this hospital."
        if (shift.hospitalId.isNotBlank() && shift.hospitalId != hospitalId) {
            return "Cross-hospital shift is not allowed."
        }
        if (!shift.active) return "Shift ${shift.shiftCode} is inactive."
        if (!ShiftAssignmentPolicy.isValidIsoDate(dateIso)) return "Invalid duty date format."
        if (!isDateInRosterPeriod(dateIso, roster.rosterYear, roster.rosterMonth)) {
            return "Date $dateIso is outside ${monthDisplayName(roster.rosterMonth)} ${roster.rosterYear}."
        }
        if (todayIso != null && dateIso < todayIso) {
            return "Cannot schedule a new duty in the past ($dateIso)."
        }

        // Duplicate / exact date overlap via Phase 12 active assignments
        val dateConflict = ShiftAssignmentPolicy.hasOverlappingActiveAssignment(
            employeeId = employee.id,
            startIso = dateIso,
            endIso = dateIso,
            existingAssignments = existingAssignments,
        )
        if (dateConflict != null) {
            return "Already assigned ${dateConflict.shiftCode} (${dateConflict.startTimeLocal}–${dateConflict.endTimeLocal}) on $dateIso."
        }

        // Check overnight spill overlap from previous day or into next day
        val adjacentConflict = existingAssignments.firstOrNull { a ->
            a.isActive() &&
                a.employeeId == employee.id &&
                (a.overnight || shift.overnight) &&
                doShiftsOverlapOnDates(
                    dateA = dateIso,
                    startA = shift.startTimeLocal,
                    endA = shift.endTimeLocal,
                    overnightA = shift.overnight,
                    dateB = a.endDateIso,
                    startB = a.startTimeLocal,
                    endB = a.endTimeLocal,
                    overnightB = a.overnight,
                )
        }
        if (adjacentConflict != null) {
            return "Overnight window overlaps ${adjacentConflict.shiftCode} (${adjacentConflict.startDateIso} ${adjacentConflict.startTimeLocal}–${adjacentConflict.endTimeLocal})."
        }
        return null
    }

    /** Computes dates within `[startIso, endIso]` matching optional recurring weekdays (empty = every day). */
    fun expandRecurringDates(
        startIso: String,
        endIso: String,
        weekdays: Set<WeekdayOption>,
        maxDays: Int = 31,
    ): List<String> {
        val base = ShiftAssignmentPolicy.expandDateRange(startIso, endIso, maxDays) ?: return emptyList()
        if (weekdays.isEmpty()) return base
        return base.filter { iso ->
            val wd = CalendarOffPolicy.weekdayOfDate(iso)
            wd != null && wd in weekdays
        }
    }

    /** Validates roster readiness before publishing. Blocks only missing assignment refs or empty roster. */
    fun evaluatePublishReadiness(
        roster: DutyRoster,
        entries: List<DutyRosterEntry>,
        knownActiveAssignmentIds: Set<String>,
    ): DutyPublishValidationSummary {
        if (roster.isArchived()) {
            return DutyPublishValidationSummary(false, entries.size, 0, 0, 0, 0, 0, "Archived rosters cannot be published.")
        }
        val active = entries.filter { it.isScheduled() }
        if (active.isEmpty()) {
            return DutyPublishValidationSummary(false, entries.size, 0, 0, 0, 0, 0, "Add at least one scheduled duty before publishing.")
        }
        val missingRefs = active.count { it.assignmentId.isBlank() || (knownActiveAssignmentIds.isNotEmpty() && it.assignmentId !in knownActiveAssignmentIds) }
        val pendingConflicts = active.count { it.isPendingConflictReview() }
        val approved = active.count { it.hasConflict() && it.parsedReviewDecision() == ConflictReviewDecision.APPROVED_EXCEPTION }
        val affectedEmps = active.map { it.employeeId }.distinct().size
        val blocking = when {
            missingRefs > 0 -> "$missingRefs duty entry reference(s) do not match an active Phase 12 shift assignment."
            pendingConflicts > 0 -> "$pendingConflicts holiday/weekly-off conflict(s) require explicit review before publishing."
            else -> null
        }
        return DutyPublishValidationSummary(
            canPublish = blocking == null,
            totalEntries = entries.size,
            activeEntries = active.size,
            pendingConflicts = pendingConflicts,
            approvedExceptions = approved,
            affectedEmployeeCount = affectedEmps,
            missingAssignmentRefs = missingRefs,
            blockingReason = blocking,
        )
    }

    fun filterEntries(entries: List<DutyRosterEntry>, filter: DutyRosterFilter): List<DutyRosterEntry> {
        val q = filter.searchQuery.trim().lowercase(Locale.ROOT)
        return entries.filter { e ->
            val matchesQ = q.isEmpty() ||
                e.employeeName.lowercase(Locale.ROOT).contains(q) ||
                e.employeeCode.lowercase(Locale.ROOT).contains(q) ||
                e.shiftCode.lowercase(Locale.ROOT).contains(q) ||
                e.shiftName.lowercase(Locale.ROOT).contains(q)
            val matchesDept = filter.departmentId.isNullOrBlank() || e.departmentId == filter.departmentId
            val matchesDesig = filter.designationId.isNullOrBlank() || e.designationId == filter.designationId
            val matchesEmp = filter.employeeId.isNullOrBlank() || e.employeeId == filter.employeeId
            val matchesShift = filter.shiftId.isNullOrBlank() || e.shiftId == filter.shiftId
            val matchesStatus = filter.entryStatus == null || e.parsedStatus() == filter.entryStatus
            matchesQ && matchesDept && matchesDesig && matchesEmp && matchesShift && matchesStatus
        }.sortedWith(compareBy({ it.dutyDateIso }, { it.startTimeLocal }, { it.employeeName }))
    }

    fun computeStats(
        roster: DutyRoster?,
        entries: List<DutyRosterEntry>,
        activeEmployeeCount: Int,
        year: Int,
        month: Int,
    ): DutyRosterStatsSummary {
        val active = entries.filter { it.isScheduled() }
        val scheduledEmpIds = active.map { it.employeeId }.distinct()
        val totalSlots = activeEmployeeCount * monthDates(year, month).size
        val unassigned = (totalSlots - active.size).coerceAtLeast(0)
        val deptCounts = active.groupingBy { it.departmentName?.takeIf { n -> n.isNotBlank() } ?: "Unassigned" }.eachCount()
        val shiftCounts = active.groupingBy { "${it.shiftCode} · ${it.shiftName}" }.eachCount()
        val pending = active.count { it.isPendingConflictReview() }
        return DutyRosterStatsSummary(
            totalEmployeesScheduled = scheduledEmpIds.size,
            totalDutyAssignments = active.size,
            unassignedDutySlots = unassigned,
            deptCounts = deptCounts,
            shiftCounts = shiftCounts,
            publicationStatusLabel = roster?.let { "${it.parsedStatus().label} (Rev ${it.revision})" } ?: "No Roster",
            pendingConflictReviews = pending,
        )
    }

    fun buildEmployeeSummary(
        publishedRosters: List<DutyRoster>,
        publishedEntries: List<DutyRosterEntry>,
        todayIso: String,
    ): EmployeeDutyRosterSummary {
        val active = publishedEntries.filter { it.isScheduled() }.sortedWith(compareBy({ it.dutyDateIso }, { it.startTimeLocal }))
        val weekEnd = ShiftAssignmentPolicy.addDays(todayIso, 6) ?: todayIso
        val monthPrefix = todayIso.take(7)
        return EmployeeDutyRosterSummary(
            todayDuties = active.filter { it.dutyDateIso == todayIso },
            upcomingDuties = active.filter { it.dutyDateIso > todayIso },
            weeklyDuties = active.filter { it.dutyDateIso in todayIso..weekEnd },
            monthlyDuties = active.filter { it.dutyDateIso.startsWith(monthPrefix) },
            publishedHistory = publishedRosters.sortedWith(compareByDescending<DutyRoster> { it.rosterYear }.thenByDescending { it.rosterMonth }),
        )
    }

    fun summarizeRoster(r: DutyRoster): String =
        "${r.name} | ${monthDisplayName(r.rosterMonth)} ${r.rosterYear} | ${r.departmentName} | ${r.status} | Rev ${r.revision}"

    fun dutyTimeWindowLabel(e: DutyRosterEntry): String =
        if (e.overnight) "${e.startTimeLocal} – ${e.endTimeLocal} (+1d)"
        else "${e.startTimeLocal} – ${e.endTimeLocal}"

    fun shiftTypeShort(raw: String): String = raw.take(3).uppercase(Locale.US)

    private fun normalizeDeptKey(deptId: String?): String =
        deptId?.trim()?.takeIf { it.isNotEmpty() } ?: ALL_DEPARTMENTS_KEY
}
