package com.example.domain.usecase

import com.example.models.AttendanceLocationConfig
import com.example.models.Employee
import com.example.models.GeofenceEvaluation
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.LocationReading
import com.example.models.OutdoorDutyApprovalMode
import com.example.models.OutdoorDutyCompletionStatus
import com.example.models.OutdoorDutyDashboardFilter
import com.example.models.OutdoorDutyImpactAssessment
import com.example.models.OutdoorDutyMetrics
import com.example.models.OutdoorDutyPolicyConfig
import com.example.models.OutdoorDutyPolicyFormInput
import com.example.models.OutdoorDutyReportRow
import com.example.models.OutdoorDutyReportType
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyRequestFormInput
import com.example.models.OutdoorDutyWorkflowStatus
import com.example.models.ResolvedHoliday
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.StaffShortageAlert
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, deterministic Phase 20 Outdoor Duty domain engine.
 * Reuses Phase 16 [AttendancePolicy] (Haversine distance, coordinate checks, risk flags)
 * and Phase 13 [CalendarOffPolicy] (weekly-off and holiday resolution).
 * Never fabricates GPS coordinates, liveness, approvals, attendance, or OT.
 */
object OutdoorDutyManagementPolicy {

    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    const val CLOCK_SKEW_TOLERANCE_SECONDS = 120L
    const val BACKEND_PENDING = "PENDING_BACKEND_VALIDATION"
    const val STORAGE_PENDING = "PENDING_STORAGE"

    fun validatePolicyForm(input: OutdoorDutyPolicyFormInput): List<String> {
        val errors = mutableListOf<String>()
        if (input.policyName.trim().length < 3) {
            errors += "Policy name must be at least 3 characters."
        }
        val minNotice = input.minNoticeHoursText.trim().toIntOrNull()
        if (minNotice == null || minNotice !in 0..720) {
            errors += "Minimum notice hours must be between 0 and 720."
        }
        val maxDuration = input.maxDurationMinutesText.trim().toIntOrNull()
        if (maxDuration == null || maxDuration !in 30..10080) {
            errors += "Maximum duty duration must be between 30 and 10080 minutes."
        }
        val maxDays = input.maxDaysPerMonthText.trim().toIntOrNull()
        if (maxDays == null || maxDays !in 1..31) {
            errors += "Maximum outdoor duty days per month must be between 1 and 31."
        }
        val maxBackdated = input.maxBackdatedDaysText.trim().toIntOrNull()
        if (maxBackdated == null || maxBackdated !in 0..30) {
            errors += "Maximum backdated days must be between 0 and 30."
        }
        val deviation = input.allowedDestinationDeviationMetersText.trim().toIntOrNull()
        if (deviation == null || deviation !in 25..50000) {
            errors += "Allowed destination deviation must be between 25 and 50000 meters."
        }
        val accuracy = input.maxAccuracyMetersText.trim().toIntOrNull()
        if (accuracy == null || accuracy !in 5..1000) {
            errors += "Maximum GPS accuracy threshold must be between 5 and 1000 meters."
        }
        val age = input.maxLocationAgeSecondsText.trim().toIntOrNull()
        if (age == null || age !in 5..600) {
            errors += "Maximum location age must be between 5 and 600 seconds."
        }
        val effFrom = parseDate(input.effectiveFromIso)
        val effTo = parseDate(input.effectiveToIso)
        if (input.effectiveFromIso.isNotBlank() && effFrom == null) {
            errors += "Effective From date must use YYYY-MM-DD."
        }
        if (input.effectiveToIso.isNotBlank() && effTo == null) {
            errors += "Effective To date must use YYYY-MM-DD."
        }
        if (effFrom != null && effTo != null && effTo.isBefore(effFrom)) {
            errors += "Effective To date cannot precede Effective From date."
        }
        return errors
    }

    fun isPolicyApplicable(
        policy: OutdoorDutyPolicyConfig,
        employee: Employee,
        dutyDateIso: String,
    ): Boolean {
        if (!policy.isActive()) return false
        if (policy.applicableDepartmentIds.isNotEmpty() &&
            (employee.departmentId.isNullOrBlank() || employee.departmentId !in policy.applicableDepartmentIds)
        ) {
            return false
        }
        if (policy.applicableDesignationIds.isNotEmpty() &&
            (employee.designationId.isNullOrBlank() || employee.designationId !in policy.applicableDesignationIds)
        ) {
            return false
        }
        if (policy.applicableEmploymentTypes.isNotEmpty() &&
            (employee.employmentType.isNullOrBlank() || employee.employmentType !in policy.applicableEmploymentTypes)
        ) {
            return false
        }
        val date = parseDate(dutyDateIso) ?: return false
        val effFrom = parseDate(policy.effectiveFromIso)
        val effTo = parseDate(policy.effectiveToIso)
        if (effFrom != null && date.isBefore(effFrom)) return false
        if (effTo != null && date.isAfter(effTo)) return false
        return true
    }

    /**
     * Computes planned duration in minutes supporting overnight and multi-day outdoor duties.
     */
    fun computeDurationMinutes(
        startDateIso: String,
        startTimeLocal: String,
        endDateIso: String,
        endTimeLocal: String,
    ): Int? {
        val sd = parseDate(startDateIso) ?: return null
        val st = parseTime(startTimeLocal) ?: return null
        val ed = parseDate(endDateIso.ifBlank { startDateIso }) ?: return null
        val et = parseTime(endTimeLocal) ?: return null
        val startDt = LocalDateTime.of(sd, st)
        val endDt = LocalDateTime.of(ed, et)
        val mins = Duration.between(startDt, endDt).toMinutes()
        return if (mins > 0 && mins <= Int.MAX_VALUE) mins.toInt() else null
    }

    fun isOvernight(startDateIso: String, endDateIso: String): Boolean {
        val sd = parseDate(startDateIso) ?: return false
        val ed = parseDate(endDateIso.ifBlank { startDateIso }) ?: return false
        return ed.isAfter(sd)
    }

    fun initialStatusForMode(mode: OutdoorDutyApprovalMode): OutdoorDutyWorkflowStatus =
        when (mode) {
            OutdoorDutyApprovalMode.HR_THEN_ADMIN -> OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION
            OutdoorDutyApprovalMode.ADMIN_ONLY -> OutdoorDutyWorkflowStatus.PENDING_ADMIN_APPROVAL
            OutdoorDutyApprovalMode.HR_ONLY -> OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION
        }

    fun initialStageForMode(mode: OutdoorDutyApprovalMode): String =
        when (mode) {
            OutdoorDutyApprovalMode.HR_THEN_ADMIN -> "HR_VERIFICATION"
            OutdoorDutyApprovalMode.ADMIN_ONLY -> "ADMIN_APPROVAL"
            OutdoorDutyApprovalMode.HR_ONLY -> "HR_FINAL_APPROVAL"
        }

    fun validateRequestForm(
        input: OutdoorDutyRequestFormInput,
        employee: Employee,
        actorUid: String,
        policy: OutdoorDutyPolicyConfig?,
        existingRequests: List<OutdoorDutyRequest>,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
    ): List<String> {
        val errors = mutableListOf<String>()
        if (!employee.isRecordActive()) {
            errors += "Only active employees can submit outdoor duty requests."
        }
        if (actorUid.isBlank() || employee.userId != actorUid) {
            errors += "Employees can only submit outdoor duty requests for their own profile."
        }
        if (policy != null && !policy.isActive()) {
            errors += "Outdoor duty is currently disabled by hospital policy."
        }
        if (policy != null && !isPolicyApplicable(policy, employee, input.dutyDateIso)) {
            errors += "Outdoor duty policy is not applicable to your department, designation, employment type, or selected date."
        }

        val startDate = parseDate(input.dutyDateIso)
        val endDate = parseDate(input.endDateIso.ifBlank { input.dutyDateIso })
        val startTime = parseTime(input.plannedStartLocal)
        val endTime = parseTime(input.plannedEndLocal)
        if (startDate == null) errors += "Duty start date must use YYYY-MM-DD."
        if (endDate == null) errors += "Duty end date must use YYYY-MM-DD."
        if (startTime == null) errors += "Start time must use HH:mm (24-hour)."
        if (endTime == null) errors += "End time must use HH:mm (24-hour)."

        if (input.destination.trim().length < 2) {
            errors += "Destination name must be at least 2 characters."
        }
        if (input.purpose.trim().length < 3) {
            errors += "Outdoor duty purpose must be at least 3 characters."
        }
        if (input.workDescription.trim().length < 5) {
            errors += "Work description must be at least 5 characters."
        }
        if (input.isEmergency && input.emergencyReason.trim().length < 5) {
            errors += "Emergency reason is mandatory for emergency outdoor duty requests."
        }
        if (policy != null && input.isEmergency && !policy.allowEmergencyRequests) {
            errors += "Emergency outdoor duty requests are disabled by policy."
        }

        val hasExpLat = input.expectedLatitudeText.isNotBlank()
        val hasExpLng = input.expectedLongitudeText.isNotBlank()
        if (hasExpLat != hasExpLng) {
            errors += "Provide both expected destination latitude and longitude, or leave both blank."
        } else if (hasExpLat && hasExpLng) {
            val lat = input.expectedLatitudeText.trim().toDoubleOrNull()
            val lng = input.expectedLongitudeText.trim().toDoubleOrNull()
            if (lat == null || lng == null || !AttendancePolicy.isValidCoordinate(lat, lng)) {
                errors += "Expected destination coordinates are invalid."
            }
        }

        if (policy?.requireSupportingDocument == true && input.supportingDocName.isNullOrBlank()) {
            errors += "A supporting document is required by hospital policy."
        }

        if (startDate != null && endDate != null && startTime != null && endTime != null) {
            val startDt = LocalDateTime.of(startDate, startTime)
            val endDt = LocalDateTime.of(endDate, endTime)
            if (!endDt.isAfter(startDt)) {
                errors += "End date/time must be after start date/time."
            } else {
                val durationMinutes = Duration.between(startDt, endDt).toMinutes().toInt()
                if (policy != null && durationMinutes > policy.maxDurationMinutes) {
                    errors += "Planned duration (${formatMinutes(durationMinutes)}) exceeds maximum allowed (${formatMinutes(policy.maxDurationMinutes)})."
                }

                val isBackdated = startDate.isBefore(nowDateTime.toLocalDate())
                if (isBackdated && policy != null) {
                    if (!policy.allowBackdatedRequests) {
                        errors += "Backdated outdoor duty requests are not allowed by policy."
                    } else {
                        val daysAgo = Duration.between(startDate.atStartOfDay(), nowDateTime.toLocalDate().atStartOfDay()).toDays()
                        if (daysAgo > policy.maxBackdatedDays) {
                            errors += "Backdated requests cannot be older than ${policy.maxBackdatedDays} day(s)."
                        }
                    }
                }

                val isAdvance = startDate.isAfter(nowDateTime.toLocalDate())
                if (isAdvance && policy != null && !policy.allowAdvanceRequests && !input.isEmergency) {
                    errors += "Advance outdoor duty requests are disabled by policy."
                }
                if (policy != null && policy.minNoticeHours > 0 && !input.isEmergency && !isBackdated) {
                    val noticeHours = Duration.between(nowDateTime, startDt).toHours()
                    if (noticeHours < policy.minNoticeHours) {
                        errors += "Minimum notice period of ${policy.minNoticeHours} hour(s) is required (unless emergency)."
                    }
                }

                // Overlap & duplicate check against active/pending requests
                if (hasOverlappingRequest(employee.id, startDt, endDt, existingRequests)) {
                    errors += "An existing pending, approved, or active outdoor duty overlaps this date/time range."
                }

                // Monthly limit check
                if (policy != null) {
                    val monthPrefix = input.dutyDateIso.take(7)
                    val usedDays = existingRequests
                        .filter { it.employeeId == employee.id }
                        .filter { it.dutyDateIso.startsWith(monthPrefix) }
                        .filter {
                            it.parsedWorkflowStatus() !in setOf(
                                OutdoorDutyWorkflowStatus.REJECTED,
                                OutdoorDutyWorkflowStatus.CANCELLED,
                                OutdoorDutyWorkflowStatus.FAILED,
                            )
                        }
                        .sumOf { countCoveredDays(it.dutyDateIso, it.effectiveEndDateIso()) }
                    val newDays = countCoveredDays(input.dutyDateIso, input.endDateIso.ifBlank { input.dutyDateIso })
                    if (usedDays + newDays > policy.maxDaysPerMonth) {
                        errors += "Monthly outdoor duty limit exceeded ($usedDays + $newDays > ${policy.maxDaysPerMonth} days)."
                    }
                }
            }
        }
        return errors
    }

    fun hasOverlappingRequest(
        employeeId: String,
        newStart: LocalDateTime,
        newEnd: LocalDateTime,
        existing: List<OutdoorDutyRequest>,
        ignoreRequestId: String? = null,
    ): Boolean {
        val activeStatuses = setOf(
            OutdoorDutyWorkflowStatus.PENDING,
            OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION,
            OutdoorDutyWorkflowStatus.PENDING_ADMIN_APPROVAL,
            OutdoorDutyWorkflowStatus.APPROVED,
            OutdoorDutyWorkflowStatus.IN_PROGRESS,
        )
        return existing.any { req ->
            if (req.employeeId != employeeId) return@any false
            if (ignoreRequestId != null && req.id == ignoreRequestId) return@any false
            if (req.parsedWorkflowStatus() !in activeStatuses) return@any false
            val sDate = parseDate(req.dutyDateIso) ?: return@any false
            val eDate = parseDate(req.effectiveEndDateIso()) ?: sDate
            val sTime = parseTime(req.plannedStartLocal) ?: LocalTime.MIN
            val eTime = parseTime(req.plannedEndLocal) ?: LocalTime.MAX
            val exStart = LocalDateTime.of(sDate, sTime)
            val exEnd = LocalDateTime.of(eDate, eTime)
            newStart.isBefore(exEnd) && newEnd.isAfter(exStart)
        }
    }

    fun countCoveredDays(startIso: String, endIso: String): Int {
        val sd = parseDate(startIso) ?: return 1
        val ed = parseDate(endIso.ifBlank { startIso }) ?: sd
        if (ed.isBefore(sd)) return 1
        return (Duration.between(sd.atStartOfDay(), ed.atStartOfDay()).toDays() + 1L).toInt()
    }

    /**
     * Read-only impact assessment across Phases 12, 13, 15, and 18.
     * Warns Admin/HR without auto-cancelling shifts/rosters or fabricating replacements.
     */
    fun assessScheduleImpacts(
        employee: Employee,
        startDateIso: String,
        endDateIso: String,
        leaveApplications: List<LeaveApplication>,
        resolvedHolidays: List<ResolvedHoliday>,
        holidayRecords: List<HolidayRecord>,
        weeklyOffPolicies: List<WeeklyOffPolicy>,
        rotationPatterns: List<RotationPattern>,
        weeklyOffExceptions: List<WeeklyOffException>,
        shiftAssignments: List<ShiftAssignment>,
        shortageAlerts: List<StaffShortageAlert>,
    ): OutdoorDutyImpactAssessment {
        val sd = parseDate(startDateIso) ?: return OutdoorDutyImpactAssessment()
        val ed = parseDate(endDateIso.ifBlank { startDateIso }) ?: sd
        val dates = generateSequence(sd) { it.plusDays(1) }
            .takeWhile { !it.isAfter(ed) }
            .map { it.format(DATE_FMT) }
            .toList()

        // Phase 18 leave conflict
        val overlappingLeave = leaveApplications.firstOrNull { app ->
            if (app.employeeId != employee.id) return@firstOrNull false
            val st = LeaveRequestStatus.fromRaw(app.requestStatus)
            if (st !in setOf(
                    LeaveRequestStatus.APPROVED,
                    LeaveRequestStatus.PENDING_HR_VERIFICATION,
                    LeaveRequestStatus.PENDING_ADMIN_APPROVAL,
                )
            ) {
                return@firstOrNull false
            }
            val lf = parseDate(app.fromDate) ?: return@firstOrNull false
            val lt = parseDate(app.toDate) ?: lf
            !sd.isAfter(lt) && !ed.isBefore(lf)
        }

        // Phase 13 holiday check
        val matchedHoliday = dates.firstNotNullOfOrNull { d ->
            resolvedHolidays.firstOrNull { it.effectiveDateIso == d }
        }
        val fallbackHolidayName = if (matchedHoliday == null) {
            holidayRecords.firstOrNull { it.isActive() && it.dateIso in dates }?.name
        } else {
            matchedHoliday.sourceHoliday.name
        }

        // Phase 13 weekly off check
        val hasWeeklyOff = dates.any { d ->
            CalendarOffPolicy.isWeeklyOffOnDate(
                employeeId = employee.id,
                departmentId = employee.departmentId,
                dateIso = d,
                policies = weeklyOffPolicies,
                rotations = rotationPatterns,
                exceptions = weeklyOffExceptions,
            ).first
        }

        // Phase 12 active shift check
        val activeShift = shiftAssignments.firstOrNull { sa ->
            sa.employeeId == employee.id && sa.isActive() &&
                dates.any { d ->
                    val afterStart = sa.startDateIso.isBlank() || d >= sa.startDateIso
                    val beforeEnd = sa.endDateIso.isBlank() || d <= sa.endDateIso
                    afterStart && beforeEnd
                }
        }
        val rosterWarning = activeShift?.let {
            "Employee is assigned to shift ${it.shiftName} (${it.startTimeLocal}–${it.endTimeLocal}). Shift is not auto-cancelled."
        }

        // Phase 15 staffing shortage warning
        val matchingShortage = shortageAlerts.firstOrNull { alert ->
            alert.dutyDateIso in dates &&
                alert.shortageCount > 0 &&
                (activeShift == null || alert.shiftId == activeShift.shiftId) &&
                (employee.departmentId.isNullOrBlank() || alert.departmentId == employee.departmentId)
        }
        val shortageWarning = matchingShortage?.let {
            "Staffing shortage alert on ${it.dutyDateIso} for ${it.departmentName} (${it.shortageCount} short). Review replacement needs manually."
        }

        return OutdoorDutyImpactAssessment(
            hasLeaveConflict = overlappingLeave != null,
            leaveConflictNote = overlappingLeave?.let {
                "Overlaps ${it.leaveTypeName} (${it.fromDate} to ${it.toDate}, ${it.requestStatus})"
            },
            hasWeeklyOffConflict = hasWeeklyOff,
            hasHolidayConflict = !fallbackHolidayName.isNullOrBlank(),
            holidayConflictName = fallbackHolidayName,
            rosterConflictWarning = rosterWarning,
            shortageImpactWarning = shortageWarning,
            shiftId = activeShift?.shiftId,
            shiftName = activeShift?.shiftName,
        )
    }

    fun canActorVerifyOrApprove(
        request: OutdoorDutyRequest,
        actorUid: String,
        isAdmin: Boolean,
        hasApprovalPerm: Boolean,
        policy: OutdoorDutyPolicyConfig?,
    ): String? {
        if (actorUid.isBlank()) return "Authentication required."
        if (request.effectiveOwnerUid() == actorUid) {
            return "Self-approval of outdoor duty requests is strictly blocked."
        }
        val requireSoD = policy?.requireSeparationOfDuties ?: true
        if (requireSoD && request.submittedByUid == actorUid) {
            return "Separation of Duties violation: submitter cannot approve own request."
        }
        val status = request.parsedWorkflowStatus()
        return when (status) {
            OutdoorDutyWorkflowStatus.PENDING,
            OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION -> {
                if (!hasApprovalPerm && !isAdmin) {
                    "You lack outdoor duty approval permission."
                } else {
                    null
                }
            }
            OutdoorDutyWorkflowStatus.PENDING_ADMIN_APPROVAL -> {
                if (!isAdmin) {
                    "Only Hospital Admin can complete final approval at this stage."
                } else if (requireSoD && request.hrVerifiedByUid == actorUid) {
                    "Separation of Duties: HR verifier cannot perform final Admin approval."
                } else {
                    null
                }
            }
            else -> "Request in status ${status.label} cannot be approved."
        }
    }

    fun validateRejection(request: OutdoorDutyRequest, actorUid: String, remarks: String): String? {
        if (request.effectiveOwnerUid() == actorUid) {
            return "Employees cannot reject their own outdoor duty request."
        }
        if (!request.isPending()) {
            return "Only pending outdoor duty requests can be rejected."
        }
        if (remarks.trim().length < 5) {
            return "Rejection remarks must be at least 5 characters."
        }
        return null
    }

    fun canStartDuty(request: OutdoorDutyRequest, actorUid: String): String? {
        if (request.effectiveOwnerUid() != actorUid) {
            return "Only the assigned employee can start this outdoor duty."
        }
        if (request.hasStarted() || request.isInProgress()) {
            return "Start Duty has already been recorded for this request."
        }
        if (request.isCompleted()) {
            return "This outdoor duty is already completed."
        }
        if (!request.isApproved()) {
            return "Start Duty is allowed only after the outdoor duty is APPROVED."
        }
        return null
    }

    fun canEndDuty(request: OutdoorDutyRequest, actorUid: String): String? {
        if (request.effectiveOwnerUid() != actorUid) {
            return "Only the assigned employee can end this outdoor duty."
        }
        if (request.hasEnded() || request.isCompleted()) {
            return "End Duty has already been recorded for this request."
        }
        if (!request.hasStarted() && !request.isInProgress()) {
            return "End Duty cannot be completed without recording Start Duty first."
        }
        return null
    }

    /**
     * Validates Start Duty or End Duty GPS reading against policy thresholds,
     * hospital geofence (informational distinction), and optional expected destination coordinates.
     * Always reports `PENDING_BACKEND_VALIDATION` on Spark Free client.
     */
    fun evaluateDutyCheckpointLocation(
        reading: LocationReading,
        request: OutdoorDutyRequest,
        policy: OutdoorDutyPolicyConfig?,
        hospitalLocations: List<AttendanceLocationConfig>,
        nowEpochMs: Long,
        isEndCheckpoint: Boolean,
    ): GeofenceEvaluation {
        val riskFlags = mutableListOf<String>()
        if (!AttendancePolicy.isValidCoordinate(reading.latitude, reading.longitude)) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "Invalid GPS coordinates received.",
                riskFlags = listOf("INVALID_COORDINATES"),
            )
        }
        val ageSeconds = ((nowEpochMs - reading.timestampEpochMs) / 1000L)
        if (ageSeconds < -CLOCK_SKEW_TOLERANCE_SECONDS) {
            riskFlags += "CLOCK_SKEW_FUTURE"
        }
        val maxAge = policy?.maxLocationAgeSeconds ?: 60
        val maxAccuracy = policy?.maxAccuracyMeters ?: 100
        val blockMock = policy?.blockMockLocations ?: true

        if (reading.isMockLocation) {
            riskFlags += "MOCK_LOCATION_DETECTED"
            if (blockMock) {
                return GeofenceEvaluation(
                    isValid = false,
                    locationAgeSeconds = ageSeconds.coerceAtLeast(0L),
                    failureReason = "Mock/fake GPS location detected. Disable mock location apps and retry.",
                    riskFlags = riskFlags.distinct(),
                )
            }
        }
        if (ageSeconds > maxAge) {
            riskFlags += "STALE_GPS_READING"
            return GeofenceEvaluation(
                isValid = false,
                locationAgeSeconds = ageSeconds,
                failureReason = "GPS reading is too old (${ageSeconds}s > ${maxAge}s). Capture a fresh location.",
                riskFlags = riskFlags.distinct(),
            )
        }
        if (reading.accuracyMeters > maxAccuracy) {
            riskFlags += "LOW_GPS_ACCURACY"
            return GeofenceEvaluation(
                isValid = false,
                locationAgeSeconds = ageSeconds.coerceAtLeast(0L),
                failureReason = "GPS accuracy is too low (${reading.accuracyMeters.roundToInt()}m > ${maxAccuracy}m).",
                riskFlags = riskFlags.distinct(),
            )
        }

        // Distinguish hospital geofence proximity from outdoor duty destination deviation
        val nearestHospital = hospitalLocations
            .filter { it.active }
            .minByOrNull { AttendancePolicy.distanceMeters(reading.latitude, reading.longitude, it.latitude, it.longitude) }
        val hospitalDist = nearestHospital?.let {
            AttendancePolicy.distanceMeters(reading.latitude, reading.longitude, it.latitude, it.longitude)
        }
        if (nearestHospital != null && hospitalDist != null && hospitalDist <= nearestHospital.geofenceRadiusMeters) {
            riskFlags += "INSIDE_HOSPITAL_GEOFENCE"
        }

        val requireThisCheckpoint = if (isEndCheckpoint) {
            policy?.requireEndLocationValidation ?: true
        } else {
            policy?.requireStartLocationValidation ?: true
        }
        var destDistance: Double? = null
        val expLat = request.expectedLatitude
        val expLng = request.expectedLongitude
        if (expLat != null && expLng != null && AttendancePolicy.isValidCoordinate(expLat, expLng)) {
            destDistance = AttendancePolicy.distanceMeters(reading.latitude, reading.longitude, expLat, expLng)
            val allowedDeviation = policy?.allowedDestinationDeviationMeters ?: 500
            if (destDistance > allowedDeviation) {
                riskFlags += "DESTINATION_DEVIATION"
                if (requireThisCheckpoint) {
                    return GeofenceEvaluation(
                        isValid = false,
                        distanceMeters = destDistance,
                        locationAgeSeconds = ageSeconds.coerceAtLeast(0L),
                        matchedLocation = nearestHospital,
                        failureReason = "Location is ${destDistance.roundToInt()}m away from expected destination (allowed: ${allowedDeviation}m).",
                        riskFlags = riskFlags.distinct(),
                    )
                }
            }
        } else {
            riskFlags += "NO_EXPECTED_DESTINATION_COORDS"
        }

        if (abs(ageSeconds) > CLOCK_SKEW_TOLERANCE_SECONDS && ageSeconds < 0) {
            return GeofenceEvaluation(
                isValid = false,
                distanceMeters = destDistance ?: hospitalDist,
                locationAgeSeconds = 0L,
                matchedLocation = nearestHospital,
                failureReason = "Device clock appears out of sync with GPS timestamp.",
                riskFlags = riskFlags.distinct(),
            )
        }

        return GeofenceEvaluation(
            isValid = true,
            distanceMeters = destDistance ?: hospitalDist,
            locationAgeSeconds = ageSeconds.coerceAtLeast(0L),
            matchedLocation = nearestHospital,
            riskFlags = riskFlags.distinct(),
        )
    }

    fun isIncompleteDue(
        request: OutdoorDutyRequest,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
    ): Boolean {
        if (!request.isInProgress() || request.hasEnded()) return false
        val endDate = parseDate(request.effectiveEndDateIso()) ?: return false
        val endTime = parseTime(request.plannedEndLocal) ?: LocalTime.of(23, 59)
        return nowDateTime.isAfter(LocalDateTime.of(endDate, endTime).plusHours(2))
    }

    fun effectiveCompletionStatus(
        request: OutdoorDutyRequest,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
    ): OutdoorDutyCompletionStatus {
        if (request.isCompleted() || request.hasEnded()) return OutdoorDutyCompletionStatus.COMPLETED
        if (request.completionStatus == OutdoorDutyCompletionStatus.FAILED.name) return OutdoorDutyCompletionStatus.FAILED
        if (request.completionStatus == OutdoorDutyCompletionStatus.INCOMPLETE.name || isIncompleteDue(request, nowDateTime)) {
            return OutdoorDutyCompletionStatus.INCOMPLETE
        }
        if (request.isInProgress() || request.hasStarted()) return OutdoorDutyCompletionStatus.IN_PROGRESS
        return OutdoorDutyCompletionStatus.NOT_STARTED
    }

    /**
     * Never grants PRESENT merely because a request is APPROVED.
     * Prevents double-counting normal hospital attendance.
     */
    fun canCountTowardAttendance(
        request: OutdoorDutyRequest,
        hasExistingHospitalAttendance: Boolean,
        policy: OutdoorDutyPolicyConfig?,
    ): Boolean {
        if (!request.isCompleted()) return false
        if (hasExistingHospitalAttendance) return false
        return policy?.attendanceRule == "COUNT_AS_OUTDOOR_DUTY_ON_COMPLETION"
    }

    /**
     * Outdoor duty duration NEVER automatically converts into OT.
     */
    fun canLinkToOvertime(request: OutdoorDutyRequest, hasSeparatelyApprovedOt: Boolean): Boolean =
        request.isCompleted() && hasSeparatelyApprovedOt

    fun filterRequests(
        requests: List<OutdoorDutyRequest>,
        filter: OutdoorDutyDashboardFilter,
    ): List<OutdoorDutyRequest> {
        val q = filter.searchQuery.trim().lowercase()
        return requests.filter { req ->
            if (!filter.departmentId.isNullOrBlank() && req.departmentId != filter.departmentId) return@filter false
            if (!filter.designationId.isNullOrBlank() && req.designationId != filter.designationId) return@filter false
            if (!filter.statusFilter.isNullOrBlank() && req.status != filter.statusFilter) return@filter false
            if (filter.fromDateIso.isNotBlank() && req.dutyDateIso < filter.fromDateIso) return@filter false
            if (filter.toDateIso.isNotBlank() && req.dutyDateIso > filter.toDateIso) return@filter false
            if (q.isNotBlank()) {
                val hay = listOf(
                    req.employeeName, req.employeeCode, req.destination,
                    req.effectivePurpose(), req.departmentName.orEmpty(),
                ).joinToString(" ").lowercase()
                if (!hay.contains(q)) return@filter false
            }
            true
        }
    }

    fun computeMetrics(
        requests: List<OutdoorDutyRequest>,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
    ): OutdoorDutyMetrics = OutdoorDutyMetrics(
        totalRequests = requests.size,
        pendingHrVerification = requests.count {
            it.parsedWorkflowStatus() in setOf(
                OutdoorDutyWorkflowStatus.PENDING,
                OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION,
            )
        },
        pendingAdminApproval = requests.count { it.parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.PENDING_ADMIN_APPROVAL },
        approvedDuties = requests.count { it.isApproved() },
        activeDuties = requests.count { it.isInProgress() },
        completedDuties = requests.count { it.isCompleted() },
        incompleteDuties = requests.count { effectiveCompletionStatus(it, nowDateTime) == OutdoorDutyCompletionStatus.INCOMPLETE },
        rejectedRequests = requests.count { it.parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.REJECTED },
    )

    fun buildReport(
        type: OutdoorDutyReportType,
        requests: List<OutdoorDutyRequest>,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
    ): List<OutdoorDutyReportRow> = when (type) {
        OutdoorDutyReportType.EMPLOYEE_WISE -> requests
            .groupBy { it.employeeId.ifBlank { it.employeeName } }
            .map { (k, list) ->
                val sample = list.first()
                OutdoorDutyReportRow(
                    key = k,
                    primaryLabel = sample.employeeName.ifBlank { k },
                    secondaryLabel = sample.departmentName.orEmpty().ifBlank { sample.employeeCode },
                    metricA = "${list.size} duties",
                    metricB = formatMinutes(list.sumOf { if (it.actualDurationMinutes > 0) it.actualDurationMinutes else it.plannedDurationMinutes }),
                    statusLabel = "${list.count { it.isCompleted() }} completed",
                )
            }
        OutdoorDutyReportType.DEPARTMENT_WISE -> requests
            .groupBy { it.departmentName?.ifBlank { "Unassigned" } ?: "Unassigned" }
            .map { (dept, list) ->
                OutdoorDutyReportRow(
                    key = dept,
                    primaryLabel = dept,
                    secondaryLabel = "${list.map { it.employeeId }.distinct().size} staff",
                    metricA = "${list.size} requests",
                    metricB = formatMinutes(list.sumOf { if (it.actualDurationMinutes > 0) it.actualDurationMinutes else it.plannedDurationMinutes }),
                    statusLabel = "${list.count { it.isCompleted() }} done / ${list.count { it.isPending() }} pending",
                )
            }
        OutdoorDutyReportType.MONTHLY_SUMMARY -> requests
            .groupBy { it.dutyDateIso.take(7).ifBlank { "Unknown" } }
            .toSortedMap(compareByDescending { it })
            .map { (month, list) ->
                OutdoorDutyReportRow(
                    key = month,
                    primaryLabel = month,
                    secondaryLabel = "${list.count { it.isApproved() || it.isCompleted() || it.isInProgress() }} approved+",
                    metricA = "${list.size} total",
                    metricB = formatMinutes(list.sumOf { it.actualDurationMinutes }),
                    statusLabel = "${list.count { it.parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.REJECTED }} rejected",
                )
            }
        OutdoorDutyReportType.DESTINATION_WISE -> requests
            .groupBy { it.destination.trim().ifBlank { "Unspecified" } }
            .map { (dest, list) ->
                OutdoorDutyReportRow(
                    key = dest,
                    primaryLabel = dest,
                    secondaryLabel = list.first().destinationAddress.ifBlank { "${list.map { it.employeeId }.distinct().size} employees" },
                    metricA = "${list.size} visits",
                    metricB = formatMinutes(list.sumOf { if (it.actualDurationMinutes > 0) it.actualDurationMinutes else it.plannedDurationMinutes }),
                    statusLabel = "${list.count { it.combinedRiskFlags().isNotEmpty() }} flagged",
                )
            }
        OutdoorDutyReportType.APPROVED_VS_REJECTED -> {
            val approved = requests.count {
                it.parsedWorkflowStatus() in setOf(
                    OutdoorDutyWorkflowStatus.APPROVED,
                    OutdoorDutyWorkflowStatus.IN_PROGRESS,
                    OutdoorDutyWorkflowStatus.COMPLETED,
                )
            }
            val rejected = requests.count { it.parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.REJECTED }
            val pending = requests.count { it.isPending() }
            val cancelled = requests.count { it.parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.CANCELLED }
            listOf(
                OutdoorDutyReportRow("approved", "Approved / Active / Completed", "Lifecycle accepted", "$approved", "", "OK"),
                OutdoorDutyReportRow("rejected", "Rejected", "Declined with remarks", "$rejected", "", "REJECTED"),
                OutdoorDutyReportRow("pending", "Pending Approval", "Awaiting HR/Admin", "$pending", "", "PENDING"),
                OutdoorDutyReportRow("cancelled", "Cancelled", "Withdrawn", "$cancelled", "", "CANCELLED"),
            )
        }
        OutdoorDutyReportType.COMPLETED_VS_INCOMPLETE -> requests
            .filter { it.isApproved() || it.isInProgress() || it.isCompleted() || it.isIncomplete() }
            .map { req ->
                val eff = effectiveCompletionStatus(req, nowDateTime)
                OutdoorDutyReportRow(
                    key = req.id,
                    primaryLabel = "${req.employeeName} — ${req.destination}",
                    secondaryLabel = "${req.dutyDateIso} (${req.plannedStartLocal}–${req.plannedEndLocal})",
                    metricA = if (req.hasStarted()) "Started" else "Not started",
                    metricB = if (req.hasEnded()) formatMinutes(req.actualDurationMinutes) else "No End Duty",
                    statusLabel = eff.name,
                )
            }
        OutdoorDutyReportType.GPS_VALIDATION_FAILURES -> requests
            .filter { it.mockLocationDetected || it.startMockDetected || it.endMockDetected || it.combinedRiskFlags().isNotEmpty() }
            .map { req ->
                OutdoorDutyReportRow(
                    key = req.id,
                    primaryLabel = "${req.employeeName} (${req.dutyDateIso})",
                    secondaryLabel = req.destination,
                    metricA = req.combinedRiskFlags().joinToString(", ").ifBlank { "FLAGGED" },
                    metricB = "Acc: ${req.accuracyMeters.roundToInt()}m",
                    statusLabel = req.validationStatus,
                )
            }
        OutdoorDutyReportType.ATTENDANCE_LINKAGE -> requests
            .map { req ->
                OutdoorDutyReportRow(
                    key = req.id,
                    primaryLabel = "${req.employeeName} (${req.dutyDateIso})",
                    secondaryLabel = req.attendanceRecordId?.let { "Attendance ID: $it" } ?: "Not linked to attendance",
                    metricA = req.attendanceCountRule,
                    metricB = req.linkedOtRequestId?.let { "OT: $it" } ?: "No OT link",
                    statusLabel = if (req.countsAsAttendance) "COUNTED" else "LINK_ONLY",
                )
            }
        OutdoorDutyReportType.DURATION_REPORT -> requests
            .map { req ->
                OutdoorDutyReportRow(
                    key = req.id,
                    primaryLabel = "${req.employeeName} — ${req.destination}",
                    secondaryLabel = "${req.dutyDateIso} -> ${req.effectiveEndDateIso()}",
                    metricA = "Plan: ${formatMinutes(req.plannedDurationMinutes)}",
                    metricB = "Actual: ${formatMinutes(req.actualDurationMinutes)}",
                    statusLabel = if (req.overnight) "OVERNIGHT" else req.status,
                )
            }
    }

    fun buildCsv(type: OutdoorDutyReportType, rows: List<OutdoorDutyReportRow>): String {
        val sb = StringBuilder()
        sb.appendLine("ReportType,Key,PrimaryLabel,SecondaryLabel,MetricA,MetricB,Status")
        rows.forEach { r ->
            sb.appendLine(
                listOf(type.name, r.key, r.primaryLabel, r.secondaryLabel, r.metricA, r.metricB, r.statusLabel)
                    .joinToString(",") { sanitizeCsvCell(it) },
            )
        }
        return sb.toString()
    }

    fun sanitizeCsvCell(raw: String): String {
        val cleaned = raw.replace("\r", " ").replace("\n", " ")
        val neutralized = if (cleaned.isNotEmpty() && cleaned[0] in charArrayOf('=', '+', '-', '@', '\t')) {
            "'$cleaned"
        } else {
            cleaned
        }
        return "\"${neutralized.replace("\"", "\"\"")}\""
    }

    fun formatMinutes(minutes: Int): String {
        if (minutes <= 0) return "0m"
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun parseDate(raw: String?): LocalDate? = raw?.trim()?.takeIf { it.isNotBlank() }?.let {
        try {
            LocalDate.parse(it, DATE_FMT)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun parseTime(raw: String?): LocalTime? = raw?.trim()?.takeIf { it.isNotBlank() }?.let {
        try {
            LocalTime.parse(it, TIME_FMT)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun currentDateIso(zoneId: String = "Asia/Kolkata"): String =
        LocalDate.now(runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.systemDefault())).format(DATE_FMT)

    fun currentTimeLocal(zoneId: String = "Asia/Kolkata"): String =
        LocalTime.now(runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.systemDefault())).format(TIME_FMT)
}
