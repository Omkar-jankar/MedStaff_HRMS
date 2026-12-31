package com.example.domain.usecase

import com.example.models.DutyRoster
import com.example.models.DutyRosterEntry
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.HospitalStaffingConfig
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.LeaveAvailabilityStatus
import com.example.models.ReplacementApprovalMode
import com.example.models.ReplacementCandidateEvaluation
import com.example.models.ReplacementRequest
import com.example.models.ReplacementRequestStatus
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.ShortageAlertStatus
import com.example.models.ShortageSeverity
import com.example.models.StaffShortageAlert
import com.example.models.StaffingAlertFilter
import com.example.models.StaffingDashboardSummary
import com.example.models.StaffingRequirement
import com.example.models.StaffingRequirementFormInput
import com.example.models.UserRole
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.util.Locale

data class StaffingValidationResult(val isValid: Boolean, val error: String? = null)

/**
 * Pure domain logic for Phase 15 Staff Shortage Alerts & Shift Replacement.
 *
 * Strictly reuses Phase 7/8/11/12/13/14 models and policies:
 * - Zero hardcoded counts, departments, designations, or shift timings.
 * - Inactive employees, cancelled assignments, duplicates, and overlapping shifts are excluded.
 * - Leave availability is explicitly reported as `NOT_VERIFIED` until Leave Management exists.
 * - Separation-of-duties and configurable approval workflows enforced before replacement execution.
 */
object StaffingPolicy {

    fun canManageShortage(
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
        permission = HrPermissionKey.STAFF_SHORTAGE_MGMT,
        hrAccountActive = hrAccountActive,
    )

    fun canManageReplacements(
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
        permission = HrPermissionKey.SHIFT_REPLACEMENT_MGMT,
        hrAccountActive = hrAccountActive,
    )

    fun alertKey(departmentId: String, designationId: String?, shiftId: String, dateIso: String): String {
        val d = departmentId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
        val dg = designationId?.trim()?.takeIf { it.isNotEmpty() }?.replace(Regex("[^A-Za-z0-9_-]"), "_")?.take(20) ?: "ALL"
        val s = shiftId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
        return "${d}_${dg}_${s}_${dateIso.trim()}"
    }

    fun validateRequirement(
        input: StaffingRequirementFormInput,
        validDepartmentIds: Set<String> = emptySet(),
        validShiftIds: Set<String> = emptySet(),
    ): StaffingValidationResult {
        if (input.departmentId.isBlank()) return StaffingValidationResult(false, "Select a department.")
        if (validDepartmentIds.isNotEmpty() && input.departmentId !in validDepartmentIds) {
            return StaffingValidationResult(false, "Selected department does not belong to this hospital.")
        }
        if (input.shiftId.isBlank()) return StaffingValidationResult(false, "Select an active shift.")
        if (validShiftIds.isNotEmpty() && input.shiftId !in validShiftIds) {
            return StaffingValidationResult(false, "Selected shift does not belong to this hospital.")
        }
        if (input.minimumRequiredStaff < 1 || input.minimumRequiredStaff > 500) {
            return StaffingValidationResult(false, "Minimum required staff must be between 1 and 500.")
        }
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.effectiveFromIso) || !ShiftAssignmentPolicy.isValidIsoDate(input.effectiveToIso)) {
            return StaffingValidationResult(false, "Enter valid dates in YYYY-MM-DD format.")
        }
        if (input.effectiveToIso < input.effectiveFromIso) {
            return StaffingValidationResult(false, "Effective To cannot precede Effective From.")
        }
        if (input.priority !in 1..10) {
            return StaffingValidationResult(false, "Priority must be between 1 and 10.")
        }
        return StaffingValidationResult(true)
    }

    fun classifySeverity(
        requiredStaff: Int,
        shortageCount: Int,
        config: HospitalStaffingConfig,
    ): ShortageSeverity {
        if (shortageCount <= 0 || requiredStaff <= 0) return ShortageSeverity.NO_SHORTAGE
        val pct = (shortageCount.toDouble() / requiredStaff.toDouble()) * 100.0
        return when {
            pct >= config.criticalShortagePercent -> ShortageSeverity.CRITICAL
            pct >= config.highShortagePercent -> ShortageSeverity.HIGH
            pct >= config.mediumShortagePercent -> ShortageSeverity.MEDIUM
            pct >= config.lowShortagePercent -> ShortageSeverity.LOW
            else -> ShortageSeverity.LOW
        }
    }

    /**
     * Counts distinct eligible active staff assigned to `(requirement, dateIso)`.
     * Excludes: inactive employees, cross-hospital employees, cancelled assignments,
     * duplicate assignments for the same employee, and overlapping shifts.
     */
    fun evaluateShortage(
        hospitalId: String,
        requirement: StaffingRequirement,
        dateIso: String,
        employees: List<Employee>,
        assignments: List<ShiftAssignment>,
        publishedRosterEntries: List<DutyRosterEntry>,
        config: HospitalStaffingConfig,
        detectedAtIso: String,
    ): StaffShortageAlert {
        val activeEmpById = employees
            .filter { it.hospitalId == hospitalId && it.isRecordActive() }
            .associateBy { it.id }

        // Gather active Phase 12 assignments covering dateIso
        val dayAssignments = assignments.filter { a ->
            a.hospitalId == hospitalId &&
                a.isActive() &&
                a.startDateIso <= dateIso &&
                a.endDateIso >= dateIso
        }

        // Detect employees who have overlapping active assignments on the same date window
        val conflictingEmpIds = dayAssignments
            .groupBy { it.employeeId }
            .filter { (_, list) ->
                list.size > 1 && hasPairwiseTimeOverlap(list, dateIso)
            }
            .keys

        val eligibleFromAssignments = dayAssignments
            .filter { a ->
                a.shiftId == requirement.shiftId &&
                    a.departmentId == requirement.departmentId &&
                    a.employeeId !in conflictingEmpIds
            }
            .mapNotNull { a -> activeEmpById[a.employeeId] }
            .filter { emp ->
                requirement.designationId.isNullOrBlank() || emp.designationId == requirement.designationId
            }
            .map { it.id }
            .toSet()

        // Also count distinct active staff from published Phase 14 roster entries referencing valid non-conflicting assignments
        val eligibleFromRoster = publishedRosterEntries
            .filter { e ->
                e.hospitalId == hospitalId &&
                    e.isScheduled() &&
                    e.dutyDateIso == dateIso &&
                    e.shiftId == requirement.shiftId &&
                    e.departmentId == requirement.departmentId &&
                    e.employeeId !in conflictingEmpIds
            }
            .mapNotNull { e -> activeEmpById[e.employeeId] }
            .filter { emp ->
                requirement.designationId.isNullOrBlank() || emp.designationId == requirement.designationId
            }
            .map { it.id }
            .toSet()

        val assignedCount = (eligibleFromAssignments + eligibleFromRoster).size
        val shortage = (requirement.minimumRequiredStaff - assignedCount).coerceAtLeast(0)
        val severity = classifySeverity(requirement.minimumRequiredStaff, shortage, config)
        val status = if (shortage > 0) ShortageAlertStatus.OPEN else ShortageAlertStatus.RESOLVED

        return StaffShortageAlert(
            id = alertKey(requirement.departmentId, requirement.designationId, requirement.shiftId, dateIso),
            hospitalId = hospitalId,
            requirementId = requirement.id,
            departmentId = requirement.departmentId,
            departmentName = requirement.departmentName,
            designationId = requirement.designationId,
            designationName = requirement.designationName,
            shiftId = requirement.shiftId,
            shiftCode = requirement.shiftCode,
            shiftName = requirement.shiftName,
            dutyDateIso = dateIso,
            requiredStaff = requirement.minimumRequiredStaff,
            assignedStaff = assignedCount,
            shortageCount = shortage,
            severity = severity.name,
            status = status.name,
            detectedAtIso = detectedAtIso,
        )
    }

    private fun hasPairwiseTimeOverlap(list: List<ShiftAssignment>, dateIso: String): Boolean {
        for (i in list.indices) {
            for (j in i + 1 until list.size) {
                val a = list[i]
                val b = list[j]
                if (a.shiftId == b.shiftId) continue
                if (DutyRosterPolicy.doShiftsOverlapOnDates(
                        dateIso, a.startTimeLocal, a.endTimeLocal, a.overnight,
                        dateIso, b.startTimeLocal, b.endTimeLocal, b.overnight,
                    )
                ) return true
            }
        }
        return false
    }

    /** Evaluates all active requirements across the requested date range. */
    fun detectAllShortages(
        hospitalId: String,
        requirements: List<StaffingRequirement>,
        dates: List<String>,
        employees: List<Employee>,
        assignments: List<ShiftAssignment>,
        publishedRosterEntries: List<DutyRosterEntry>,
        config: HospitalStaffingConfig,
        detectedAtIso: String,
    ): List<StaffShortageAlert> {
        val alerts = mutableListOf<StaffShortageAlert>()
        // Deduplicate by alertKey, picking highest priority requirement when overlapping rules exist.
        val sortedReqs = requirements.filter { it.isActive() }.sortedByDescending { it.priority }
        val seenKeys = mutableSetOf<String>()
        for (d in dates.distinct().sorted()) {
            for (req in sortedReqs) {
                if (d < req.effectiveFromIso || d > req.effectiveToIso) continue
                val key = alertKey(req.departmentId, req.designationId, req.shiftId, d)
                if (!seenKeys.add(key)) continue
                alerts += evaluateShortage(
                    hospitalId = hospitalId,
                    requirement = req,
                    dateIso = d,
                    employees = employees,
                    assignments = assignments,
                    publishedRosterEntries = publishedRosterEntries,
                    config = config,
                    detectedAtIso = detectedAtIso,
                )
            }
        }
        return alerts.sortedWith(compareBy({ it.parsedStatus() != ShortageAlertStatus.OPEN }, { it.parsedSeverity().sortOrder }, { it.dutyDateIso }))
    }

    /** Evaluates candidate employee availability for shift replacement without fabricating leave records. */
    fun evaluateReplacementCandidate(
        hospitalId: String,
        candidate: Employee,
        originalEmployeeId: String,
        requiredDepartmentId: String?,
        requiredDesignationId: String?,
        shift: ShiftDefinition,
        dutyDateIso: String,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
    ): ReplacementCandidateEvaluation {
        if (candidate.id == originalEmployeeId) {
            return ReplacementCandidateEvaluation(candidate, false, "Cannot replace employee with themselves.")
        }
        if (candidate.hospitalId.isNotBlank() && candidate.hospitalId != hospitalId) {
            return ReplacementCandidateEvaluation(candidate, false, "Cross-hospital employee is not allowed.")
        }
        if (!candidate.isRecordActive()) {
            return ReplacementCandidateEvaluation(candidate, false, "Employee is inactive.")
        }
        if (!requiredDepartmentId.isNullOrBlank() && candidate.departmentId != requiredDepartmentId) {
            return ReplacementCandidateEvaluation(candidate, false, "Different department.")
        }
        if (!requiredDesignationId.isNullOrBlank() && candidate.designationId != requiredDesignationId) {
            return ReplacementCandidateEvaluation(candidate, false, "Designation does not match requirement.")
        }
        val dateConflict = ShiftAssignmentPolicy.hasOverlappingActiveAssignment(
            employeeId = candidate.id,
            startIso = dutyDateIso,
            endIso = dutyDateIso,
            existingAssignments = existingAssignments,
        )
        if (dateConflict != null) {
            return ReplacementCandidateEvaluation(candidate, false, "Already assigned ${dateConflict.shiftCode} on $dutyDateIso.")
        }
        val overnightOverlap = existingAssignments.firstOrNull { a ->
            a.isActive() &&
                a.employeeId == candidate.id &&
                (a.overnight || shift.overnight) &&
                DutyRosterPolicy.doShiftsOverlapOnDates(
                    dutyDateIso, shift.startTimeLocal, shift.endTimeLocal, shift.overnight,
                    a.endDateIso, a.startTimeLocal, a.endTimeLocal, a.overnight,
                )
        }
        if (overnightOverlap != null) {
            return ReplacementCandidateEvaluation(candidate, false, "Overnight overlap with ${overnightOverlap.shiftCode}.")
        }
        val rosterBusy = rosterEntries.firstOrNull { e ->
            e.isScheduled() && e.employeeId == candidate.id && e.dutyDateIso == dutyDateIso
        }
        if (rosterBusy != null) {
            return ReplacementCandidateEvaluation(candidate, false, "Already rostered on ${rosterBusy.shiftCode}.")
        }

        val calConflict = DutyRosterPolicy.evaluateCalendarConflict(
            employeeId = candidate.id,
            departmentId = candidate.departmentId,
            dateIso = dutyDateIso,
            holidays = holidays,
            policies = policies,
            rotations = rotations,
            exceptions = exceptions,
        )
        return ReplacementCandidateEvaluation(
            employee = candidate,
            eligible = true,
            blockingReason = null,
            conflictWarning = if (calConflict.hasConflict) "${calConflict.type.label}: ${calConflict.details.orEmpty()}" else null,
            leaveAvailability = LeaveAvailabilityStatus.NOT_VERIFIED,
        )
    }

    /** Enforces configurable approval workflow and separation of duties. */
    fun canApproveStep(
        request: ReplacementRequest,
        actorUid: String,
        actorRole: UserRole,
        hasReplacementPermission: Boolean,
        config: HospitalStaffingConfig,
    ): StaffingValidationResult {
        if (request.isTerminal()) {
            return StaffingValidationResult(false, "Request is already ${request.parsedStatus().label}.")
        }
        if (request.parsedStatus() == ReplacementRequestStatus.APPROVED) {
            return StaffingValidationResult(false, "Request has already been approved.")
        }
        if (config.requireSeparationOfDuties && request.requestedByUid == actorUid) {
            return StaffingValidationResult(false, "Separation of duties: requester cannot approve their own request.")
        }
        val isAdmin = actorRole == UserRole.HOSPITAL_ADMIN
        val isAuthHr = actorRole == UserRole.HR_MANAGER && hasReplacementPermission
        if (!isAdmin && !isAuthHr) {
            return StaffingValidationResult(false, "Caller is not authorized to approve shift replacements.")
        }
        return when (config.parsedApprovalMode()) {
            ReplacementApprovalMode.ADMIN_ONLY ->
                if (isAdmin) StaffingValidationResult(true)
                else StaffingValidationResult(false, "Hospital Admin approval is required.")
            ReplacementApprovalMode.HR_ONLY ->
                if (isAuthHr || isAdmin) StaffingValidationResult(true)
                else StaffingValidationResult(false, "Authorized HR approval is required.")
            ReplacementApprovalMode.HR_THEN_ADMIN -> when (request.parsedStatus()) {
                ReplacementRequestStatus.PENDING ->
                    if (isAuthHr || isAdmin) StaffingValidationResult(true)
                    else StaffingValidationResult(false, "HR review is required first.")
                ReplacementRequestStatus.HR_APPROVED ->
                    if (isAdmin) StaffingValidationResult(true)
                    else StaffingValidationResult(false, "Final Hospital Admin approval is required.")
                else -> StaffingValidationResult(false, "Invalid status for approval: ${request.status}")
            }
        }
    }

    /** Determines next status after an authorized approval click. */
    fun nextStatusOnApproval(
        current: ReplacementRequestStatus,
        actorRole: UserRole,
        config: HospitalStaffingConfig,
    ): ReplacementRequestStatus = when (config.parsedApprovalMode()) {
        ReplacementApprovalMode.ADMIN_ONLY -> ReplacementRequestStatus.APPROVED
        ReplacementApprovalMode.HR_ONLY -> ReplacementRequestStatus.APPROVED
        ReplacementApprovalMode.HR_THEN_ADMIN ->
            if (current == ReplacementRequestStatus.PENDING && actorRole == UserRole.HR_MANAGER) {
                ReplacementRequestStatus.HR_APPROVED
            } else {
                ReplacementRequestStatus.APPROVED
            }
    }

    fun filterAlerts(alerts: List<StaffShortageAlert>, filter: StaffingAlertFilter): List<StaffShortageAlert> =
        alerts.filter { a ->
            val mDept = filter.departmentId.isNullOrBlank() || a.departmentId == filter.departmentId
            val mShift = filter.shiftId.isNullOrBlank() || a.shiftId == filter.shiftId
            val mDate = filter.dateIso.isBlank() || a.dutyDateIso == filter.dateIso.trim()
            val mSev = filter.severity == null || a.parsedSeverity() == filter.severity
            val mStatus = filter.status == null || a.parsedStatus() == filter.status
            mDept && mShift && mDate && mSev && mStatus
        }

    fun summarizeDashboard(
        alerts: List<StaffShortageAlert>,
        requests: List<ReplacementRequest>,
    ): StaffingDashboardSummary {
        val open = alerts.filter { it.isOpen() }
        return StaffingDashboardSummary(
            totalAlerts = open.size,
            criticalAlerts = open.count { it.parsedSeverity() == ShortageSeverity.CRITICAL },
            highAlerts = open.count { it.parsedSeverity() == ShortageSeverity.HIGH },
            resolvedAlerts = alerts.count { !it.isOpen() },
            pendingReplacements = requests.count {
                it.parsedStatus() in setOf(ReplacementRequestStatus.PENDING, ReplacementRequestStatus.HR_APPROVED, ReplacementRequestStatus.APPROVED)
            },
            byDepartment = open.groupingBy { it.departmentName.ifBlank { it.departmentId } }.eachCount(),
            byShift = open.groupingBy { "${it.shiftCode} · ${it.shiftName}" }.eachCount(),
            byDate = open.groupingBy { it.dutyDateIso }.eachCount(),
        )
    }

    fun isSelfReplacementAttempt(actorUid: String, originalEmployeeUserId: String, replacementEmployeeUserId: String): Boolean =
        actorUid.isNotBlank() && (actorUid == originalEmployeeUserId || actorUid == replacementEmployeeUserId)

    fun summarizeRequirement(r: StaffingRequirement): String =
        "${r.departmentName} | ${r.shiftCode} | Min ${r.minimumRequiredStaff} | ${r.effectiveFromIso}..${r.effectiveToIso} | ${r.status}"

    fun summarizeRequest(r: ReplacementRequest): String =
        "${r.originalEmployeeCode} -> ${r.replacementEmployeeCode} | ${r.shiftCode} | ${r.dutyDateIso} | ${r.status}"
}
