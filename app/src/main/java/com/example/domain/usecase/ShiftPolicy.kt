package com.example.domain.usecase

import com.example.models.BreakType
import com.example.models.Department
import com.example.models.DepartmentShiftCount
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.PlatformAuditEventType
import com.example.models.ShiftBreakEntry
import com.example.models.ShiftDashboardStats
import com.example.models.ShiftDayOfWeek
import com.example.models.ShiftDefinition
import com.example.models.ShiftFilter
import com.example.models.ShiftFormInput
import com.example.models.ShiftStatus
import com.example.models.ShiftTimeCalculationResult
import com.example.models.UserRole
import java.util.Locale
import java.util.TimeZone

data class ShiftValidationResult(
    val isValid: Boolean,
    val error: String? = null,
    val timing: ShiftTimeCalculationResult? = null,
)

/**
 * Pure domain time calculation, validation, history classification, reporting, and RBAC engine
 * for Phase 11 Custom Shift Management.
 *
 * Key invariants:
 * - Strict 24-hour HH:mm format, API-24 safe (no java.time dependency).
 * - Overnight shifts (e.g., 22:00 -> 06:00) compute exact 480-minute gross duration.
 * - Unpaid breaks deduct from gross duration; total break time must be strictly less than gross shift duration.
 * - Reuses existing Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT` (`shiftRosterMgmt`) without auto-granting permissions.
 * - Late mark rules NEVER trigger automatic salary deductions in this phase.
 */
object ShiftPolicy {

    private val TIME_24H_REGEX = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")
    private val CODE_SAFE_REGEX = Regex("[^A-Z0-9_\\-]")
    private const val MINUTES_PER_DAY = 1440

    fun normalizeShiftCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).replace(CODE_SAFE_REGEX, "")

    fun shiftCodeIndexKey(normalizedCode: String): String =
        "sc_${normalizedCode.lowercase(Locale.ROOT)}"

    fun parseTime24h(raw: String?): Int? {
        val trimmed = raw?.trim().orEmpty()
        val match = TIME_24H_REGEX.matchEntire(trimmed) ?: return null
        val hh = match.groupValues[1].toIntOrNull() ?: return null
        val mm = match.groupValues[2].toIntOrNull() ?: return null
        return hh * 60 + mm
    }

    fun formatMinutesAsHours(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return if (m == 0) "${h}h" else "${h}h ${m}m"
    }

    fun formatMinutesOfDay(minutesOfDay: Int): String {
        val wrapped = ((minutesOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return String.format(Locale.US, "%02d:%02d", wrapped / 60, wrapped % 60)
    }

    fun isValidTimezone(tzId: String?): Boolean {
        val clean = tzId?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return TimeZone.getAvailableIDs().any { it == clean }
    }

    /**
     * Computes exact elapsed minutes from [startMin] to [endMin] wrapping across midnight when needed.
     * Returns null when [startMin] == [endMin] (zero-length shift disallowed).
     */
    fun elapsedMinutes(startMin: Int, endMin: Int): Int? {
        if (startMin == endMin) return null
        return if (endMin > startMin) endMin - startMin else (MINUTES_PER_DAY - startMin) + endMin
    }

    /**
     * Checks whether a break window `[breakStart, breakEnd]` fits strictly inside a shift window
     * `[shiftStart, shiftStart + grossDuration]`, handling midnight wrap-around correctly.
     */
    fun isBreakWithinShift(
        shiftStartMin: Int,
        grossDurationMin: Int,
        breakStartMin: Int,
        breakEndMin: Int,
    ): Boolean {
        val breakDur = elapsedMinutes(breakStartMin, breakEndMin) ?: return false
        if (breakDur >= grossDurationMin) return false
        val relStart = (breakStartMin - shiftStartMin + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return relStart >= 0 && (relStart + breakDur) <= grossDurationMin
    }

    fun calculateShiftTiming(
        startTimeLocal: String,
        endTimeLocal: String,
        breakDurationMinutes: Int,
        breaks: List<ShiftBreakEntry> = emptyList(),
        hospitalTimezone: String = "Asia/Kolkata",
    ): ShiftTimeCalculationResult {
        val startMin = parseTime24h(startTimeLocal)
            ?: return ShiftTimeCalculationResult(false, "Enter a valid 24-hour start time (HH:mm).")
        val endMin = parseTime24h(endTimeLocal)
            ?: return ShiftTimeCalculationResult(false, "Enter a valid 24-hour end time (HH:mm).")
        val tz = hospitalTimezone.trim()
        if (!isValidTimezone(tz)) {
            return ShiftTimeCalculationResult(false, "Invalid hospital timezone ID: $tz.")
        }
        val gross = elapsedMinutes(startMin, endMin)
            ?: return ShiftTimeCalculationResult(false, "Shift start and end times cannot be identical.")
        val overnight = endMin < startMin

        var paid = 0
        var unpaid = 0
        if (breaks.isNotEmpty()) {
            breaks.forEachIndexed { idx, b ->
                if (b.label.trim().isEmpty()) {
                    return ShiftTimeCalculationResult(false, "Break #${idx + 1} requires a label.")
                }
                val hasWindow = b.startTimeLocal.isNotBlank() || b.endTimeLocal.isNotBlank()
                val dur = if (hasWindow) {
                    val bs = parseTime24h(b.startTimeLocal)
                        ?: return ShiftTimeCalculationResult(false, "Break '${b.label}' has an invalid start time (HH:mm).")
                    val be = parseTime24h(b.endTimeLocal)
                        ?: return ShiftTimeCalculationResult(false, "Break '${b.label}' has an invalid end time (HH:mm).")
                    val bd = elapsedMinutes(bs, be)
                        ?: return ShiftTimeCalculationResult(false, "Break '${b.label}' start and end times cannot be identical.")
                    if (!isBreakWithinShift(startMin, gross, bs, be)) {
                        return ShiftTimeCalculationResult(false, "Break '${b.label}' must fall within the shift timing window.")
                    }
                    bd
                } else {
                    if (b.durationMinutes <= 0) {
                        return ShiftTimeCalculationResult(false, "Break '${b.label}' duration must be greater than 0 minutes.")
                    }
                    b.durationMinutes
                }
                if (b.parsedBreakType() == BreakType.PAID) paid += dur else unpaid += dur
            }
        } else {
            if (breakDurationMinutes < 0) {
                return ShiftTimeCalculationResult(false, "Break duration cannot be negative.")
            }
            unpaid = breakDurationMinutes
        }

        val totalBreak = paid + unpaid
        if (totalBreak >= gross) {
            return ShiftTimeCalculationResult(
                false,
                "Total break duration (${totalBreak}m) must be less than shift duration (${gross}m).",
            )
        }
        val netWorking = (gross - unpaid).coerceAtLeast(1)
        return ShiftTimeCalculationResult(
            isValid = true,
            startMinutesOfDay = startMin,
            endMinutesOfDay = endMin,
            overnight = overnight,
            grossDurationMinutes = gross,
            paidBreakMinutes = paid,
            unpaidBreakMinutes = unpaid,
            totalBreakMinutes = totalBreak,
            netWorkingMinutes = netWorking,
            timezoneId = tz,
        )
    }

    fun validateShiftForm(
        input: ShiftFormInput,
        hospitalId: String,
        availableDepartments: List<Department>,
        allowInactiveExistingDeptId: String? = null,
    ): ShiftValidationResult {
        val name = input.name.trim()
        if (name.length !in 2..80) {
            return ShiftValidationResult(false, "Shift name must be between 2 and 80 characters.")
        }
        val code = normalizeShiftCode(input.shiftCode)
        if (code.length !in 2..24) {
            return ShiftValidationResult(false, "Shift code must be 2–24 alphanumeric, '_' or '-' characters.")
        }
        if (input.description.trim().length > 400) {
            return ShiftValidationResult(false, "Description must not exceed 400 characters.")
        }

        val deptId = input.departmentId?.trim()?.takeIf { it.isNotEmpty() }
        if (deptId != null) {
            val dept = availableDepartments.firstOrNull { it.id == deptId }
                ?: return ShiftValidationResult(false, "Selected department does not belong to this hospital.")
            if (dept.hospitalId.isNotBlank() && dept.hospitalId != hospitalId) {
                return ShiftValidationResult(false, "Cross-hospital department assignment is not allowed.")
            }
            if (!dept.active && deptId != allowInactiveExistingDeptId) {
                return ShiftValidationResult(false, "Cannot assign shift to an inactive department.")
            }
        }

        val timing = calculateShiftTiming(
            startTimeLocal = input.startTimeLocal,
            endTimeLocal = input.endTimeLocal,
            breakDurationMinutes = input.breakDurationMinutes,
            breaks = input.breaks,
            hospitalTimezone = input.hospitalTimezone,
        )
        if (!timing.isValid) {
            return ShiftValidationResult(false, timing.error, timing)
        }

        if (input.gracePeriodMinutes !in 0..180) {
            return ShiftValidationResult(false, "Grace period must be between 0 and 180 minutes.")
        }
        if (input.lateMarkThresholdMinutes !in 0..360) {
            return ShiftValidationResult(false, "Late mark threshold must be between 0 and 360 minutes.")
        }
        if (input.lateMarkAfterGrace && input.lateMarkThresholdMinutes < input.gracePeriodMinutes) {
            return ShiftValidationResult(false, "Late mark threshold cannot be less than grace period when Late Mark After Grace is enabled.")
        }
        if (input.lateMarkThresholdMinutes >= timing.grossDurationMinutes) {
            return ShiftValidationResult(false, "Late mark threshold must be less than total shift duration.")
        }
        if (input.maxLateMarksPerPeriod !in 0..31) {
            return ShiftValidationResult(false, "Max late marks must be between 0 and 31.")
        }
        if (input.lateMarkPeriodDays !in 1..365) {
            return ShiftValidationResult(false, "Late mark evaluation period must be between 1 and 365 days.")
        }

        if (input.halfDayWorkingHoursMinutes !in 0..timing.netWorkingMinutes) {
            return ShiftValidationResult(false, "Half-day working hours must be between 0 and net working duration (${timing.netWorkingMinutes}m).")
        }
        if (input.halfDayThresholdMinutes !in 0..timing.grossDurationMinutes) {
            return ShiftValidationResult(false, "Half-day threshold must be between 0 and gross shift duration (${timing.grossDurationMinutes}m).")
        }
        if (input.minimumPresenceMinutes !in 0..timing.netWorkingMinutes) {
            return ShiftValidationResult(false, "Minimum presence duration must be between 0 and net working duration (${timing.netWorkingMinutes}m).")
        }

        if (input.minWorkingHoursMinutes <= 0 || input.minWorkingHoursMinutes > timing.netWorkingMinutes) {
            return ShiftValidationResult(false, "Minimum working hours must be greater than 0 and at most ${timing.netWorkingMinutes}m.")
        }
        if (input.maxWorkingHoursMinutes < input.minWorkingHoursMinutes || input.maxWorkingHoursMinutes > 1440) {
            return ShiftValidationResult(false, "Maximum working hours must be at least minimum working hours and at most 24 hours.")
        }
        if (input.halfDayWorkingHoursMinutes > input.minWorkingHoursMinutes) {
            return ShiftValidationResult(false, "Half-day working hours cannot exceed minimum full-day working hours.")
        }
        if (input.weeklyWorkingDays.isEmpty()) {
            return ShiftValidationResult(false, "Select at least one weekly working day.")
        }
        return ShiftValidationResult(true, null, timing)
    }

    /**
     * Authoritative RBAC check reusing existing Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT`.
     * Never grants new permissions automatically.
     */
    fun canManageShifts(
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

    /** Determines all granular audit/history events triggered by updating [previous] to [updated]. */
    fun classifyUpdateEvents(previous: ShiftDefinition, updated: ShiftDefinition): List<PlatformAuditEventType> {
        val events = mutableListOf<PlatformAuditEventType>()
        if (previous.active != updated.active) {
            events += if (updated.active) PlatformAuditEventType.SHIFT_ACTIVATED else PlatformAuditEventType.SHIFT_DEACTIVATED
        }
        if (previous.startTimeLocal != updated.startTimeLocal ||
            previous.endTimeLocal != updated.endTimeLocal ||
            previous.hospitalTimezone != updated.hospitalTimezone ||
            previous.overnight != updated.overnight
        ) {
            events += PlatformAuditEventType.SHIFT_TIMING_UPDATED
        }
        if (previous.breakDurationMinutes != updated.breakDurationMinutes ||
            previous.paidBreakMinutes != updated.paidBreakMinutes ||
            previous.unpaidBreakMinutes != updated.unpaidBreakMinutes ||
            previous.breaks != updated.breaks
        ) {
            events += PlatformAuditEventType.SHIFT_BREAK_POLICY_UPDATED
        }
        if (previous.gracePeriodMinutes != updated.gracePeriodMinutes ||
            previous.lateMarkAfterGrace != updated.lateMarkAfterGrace ||
            previous.lateMarkThresholdMinutes != updated.lateMarkThresholdMinutes ||
            previous.maxLateMarksPerPeriod != updated.maxLateMarksPerPeriod ||
            previous.lateMarkPeriodDays != updated.lateMarkPeriodDays ||
            previous.lateMarkAction != updated.lateMarkAction ||
            previous.halfDayWorkingHoursMinutes != updated.halfDayWorkingHoursMinutes ||
            previous.halfDayThresholdMinutes != updated.halfDayThresholdMinutes ||
            previous.minimumPresenceMinutes != updated.minimumPresenceMinutes ||
            previous.halfDayEvaluationPolicy != updated.halfDayEvaluationPolicy
        ) {
            events += PlatformAuditEventType.SHIFT_ATTENDANCE_POLICY_UPDATED
        }
        if (events.isEmpty() ||
            previous.name != updated.name ||
            previous.shiftCode != updated.shiftCode ||
            previous.description != updated.description ||
            previous.departmentId != updated.departmentId ||
            previous.shiftType != updated.shiftType ||
            previous.minWorkingHoursMinutes != updated.minWorkingHoursMinutes ||
            previous.maxWorkingHoursMinutes != updated.maxWorkingHoursMinutes ||
            previous.weeklyWorkingDays != updated.weeklyWorkingDays
        ) {
            events += PlatformAuditEventType.SHIFT_UPDATED
        }
        return events.distinct()
    }

    fun summarizeShiftForHistory(shift: ShiftDefinition): String =
        "${shift.shiftCode} (${shift.name}) | ${shift.startTimeLocal}–${shift.endTimeLocal} " +
            "${if (shift.overnight) "[Overnight]" else "[Same-day]"} | " +
            "Breaks: ${shift.totalBreakMinutes()}m (paid ${shift.paidBreakMinutes}m, unpaid ${shift.unpaidBreakMinutes}m) | " +
            "Net: ${shift.netWorkingMinutes}m | Grace: ${shift.gracePeriodMinutes}m | " +
            "Late: ${shift.lateMarkThresholdMinutes}m (${shift.lateMarkAction}) | " +
            "Half-day: ${shift.halfDayWorkingHoursMinutes}m | Status: ${if (shift.active) "ACTIVE" else "INACTIVE"}"

    fun filterShifts(shifts: List<ShiftDefinition>, filter: ShiftFilter): List<ShiftDefinition> {
        val q = filter.searchQuery.trim().lowercase(Locale.ROOT)
        return shifts.filter { s ->
            val matchesQuery = q.isEmpty() ||
                s.name.lowercase(Locale.ROOT).contains(q) ||
                s.shiftCode.lowercase(Locale.ROOT).contains(q) ||
                (s.departmentName?.lowercase(Locale.ROOT)?.contains(q) == true)
            val matchesDept = when {
                filter.generalOnly -> s.isGeneralShift()
                !filter.departmentId.isNullOrBlank() -> s.departmentId == filter.departmentId
                else -> true
            }
            val matchesStatus = filter.status == null || s.parsedStatus() == filter.status
            matchesQuery && matchesDept && matchesStatus
        }
    }

    fun computeDashboardStats(
        shifts: List<ShiftDefinition>,
        departments: List<Department>,
    ): ShiftDashboardStats {
        val deptMap = departments.associateBy { it.id }
        val active = shifts.count { it.active }
        val inactive = shifts.size - active
        val grouped = shifts.groupBy { it.departmentId?.takeIf { id -> id.isNotBlank() } }
            .map { (deptId, list) ->
                val label = if (deptId == null) "General (All Departments)"
                else deptMap[deptId]?.name ?: list.firstOrNull()?.departmentName ?: deptId
                DepartmentShiftCount(deptId, label, list.size)
            }
            .sortedByDescending { it.shiftCount }
        val recent = shifts.sortedByDescending { it.updatedAt?.seconds ?: 0L }.take(5)
        return ShiftDashboardStats(
            totalShifts = shifts.size,
            activeShifts = active,
            inactiveShifts = inactive,
            departmentCounts = grouped,
            recentlyUpdated = recent,
        )
    }

    fun resolveBreakMinutes(b: ShiftBreakEntry): Int {
        val bs = parseTime24h(b.startTimeLocal)
        val be = parseTime24h(b.endTimeLocal)
        if (bs != null && be != null) {
            elapsedMinutes(bs, be)?.let { return it }
        }
        return b.durationMinutes.coerceAtLeast(0)
    }

    fun formatDays(days: List<String>): String =
        days.mapNotNull { ShiftDayOfWeek.fromRaw(it)?.shortLabel }.joinToString(", ").ifBlank { "—" }
}
