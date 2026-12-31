package com.example.domain.usecase

import com.example.models.AttendanceCorrectionConfig
import com.example.models.AttendanceCorrectionFormInput
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceCorrectionType
import com.example.models.CorrectionApprovalMode
import com.example.models.CorrectionDashboardMetrics
import com.example.models.CorrectionReportRow
import com.example.models.CorrectionReportType
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HrPermissions
import com.example.models.PayrollRecord
import com.example.models.PayrollStatus
import com.example.models.UserRole
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure domain validation, workflow state machine, payroll traceability checks,
 * reporting, and CSV-injection-safe export helpers for Phase 17.
 */
object AttendanceCorrectionPolicy {

    private val DATE_ISO_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val TIME_24H_REGEX = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")

    fun canManageCorrections(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        permissions: HrPermissions = HrPermissions(),
        hrAccountActive: Boolean = false,
    ): Boolean {
        if (callerHospitalId.isNullOrBlank() || callerHospitalId != targetHospitalId) return false
        return when (role) {
            UserRole.HOSPITAL_ADMIN -> true
            UserRole.HR_MANAGER -> hrAccountActive && permissions.attendanceMgmt
            else -> false
        }
    }

    fun initialSubmittedStatus(mode: CorrectionApprovalMode): AttendanceCorrectionStatus = when (mode) {
        CorrectionApprovalMode.ADMIN_ONLY -> AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL
        CorrectionApprovalMode.HR_THEN_ADMIN -> AttendanceCorrectionStatus.PENDING_HR_VERIFICATION
        CorrectionApprovalMode.HR_ONLY -> AttendanceCorrectionStatus.PENDING_HR_VERIFICATION
    }

    /**
     * Validates a correction request before creating it.
     * Never modifies the original attendance record.
     */
    fun validateSubmission(
        employee: Employee?,
        callerUid: String,
        hospitalId: String,
        attendance: GpsAttendanceRecord?,
        input: AttendanceCorrectionFormInput,
        existingRequests: List<AttendanceCorrectionRequest>,
        config: AttendanceCorrectionConfig,
        todayIso: String,
        timezoneId: String = "Asia/Kolkata",
    ): String? {
        if (callerUid.isBlank()) return "Authenticated employee session is required."
        if (employee == null) return "Employee profile not found."
        if (employee.hospitalId != hospitalId) return "Cross-hospital correction request is blocked."
        if (!employee.isRecordActive()) return "Inactive employees cannot submit correction requests."
        if (attendance == null) return "Select a valid attendance record to correct."
        if (attendance.hospitalId != hospitalId) return "Attendance record belongs to another hospital."
        if (attendance.employeeId != employee.id && attendance.userId != callerUid) {
            return "You can only request corrections for your own attendance records."
        }

        val dateIso = input.attendanceDate.trim().ifBlank { attendance.effectiveDateIso() }
        if (!DATE_ISO_REGEX.matches(dateIso)) return "Enter a valid attendance date (YYYY-MM-DD)."
        if (!config.allowFutureAttendanceDates && dateIso > todayIso) {
            return "Future attendance dates cannot be corrected under current hospital policy."
        }
        val reqDate = input.requestedAttendanceDate.trim()
        if (input.correctionType == AttendanceCorrectionType.INCORRECT_ATTENDANCE_DATE) {
            if (!DATE_ISO_REGEX.matches(reqDate)) return "Enter a valid requested attendance date (YYYY-MM-DD)."
            if (!config.allowFutureAttendanceDates && reqDate > todayIso) {
                return "Requested attendance date cannot be in the future."
            }
        }

        if (input.reason.trim().length < 5) {
            return "Please enter a clear reason (at least 5 characters)."
        }

        if (config.requireDocumentForMissingPunch &&
            input.correctionType in setOf(AttendanceCorrectionType.MISSING_CHECK_IN, AttendanceCorrectionType.MISSING_CHECK_OUT) &&
            input.supportingDocument == null
        ) {
            return "Supporting document metadata is required for missing punch corrections."
        }

        // Duplicate active/pending request guard for same attendanceId + correctionType
        val duplicate = existingRequests.any { req ->
            req.attendanceId == attendance.id &&
                req.parsedType() == input.correctionType &&
                req.parsedStatus().isActiveLock()
        }
        if (duplicate) {
            return "A pending ${input.correctionType.label} request already exists for this attendance record."
        }

        val inTime = input.requestedCheckInTime.trim()
        val outTime = input.requestedCheckOutTime.trim()
        val needsIn = input.correctionType in setOf(
            AttendanceCorrectionType.MISSING_CHECK_IN,
            AttendanceCorrectionType.INCORRECT_CHECK_IN_TIME,
        )
        val needsOut = input.correctionType in setOf(
            AttendanceCorrectionType.MISSING_CHECK_OUT,
            AttendanceCorrectionType.INCORRECT_CHECK_OUT_TIME,
        )
        if (needsIn && !TIME_24H_REGEX.matches(inTime)) {
            return "Enter a valid requested Check In time in 24-hour HH:mm format."
        }
        if (needsOut && !TIME_24H_REGEX.matches(outTime)) {
            return "Enter a valid requested Check Out time in 24-hour HH:mm format."
        }
        if (inTime.isNotBlank() && !TIME_24H_REGEX.matches(inTime)) {
            return "Requested Check In time must use 24-hour HH:mm format."
        }
        if (outTime.isNotBlank() && !TIME_24H_REGEX.matches(outTime)) {
            return "Requested Check Out time must use 24-hour HH:mm format."
        }

        // Validate Check In <= Check Out (with overnight shift support)
        val effectiveIn = inTime.ifBlank { formatTimestampLocal(attendance.checkInTime?.toDate(), timezoneId) }
        val effectiveOut = outTime.ifBlank { formatTimestampLocal(attendance.checkOutTime?.toDate(), timezoneId) }
        val isOvernight = input.requestedOvernight || attendance.shiftOvernight
        if (!effectiveIn.isNullOrBlank() && !effectiveOut.isNullOrBlank()) {
            val rangeError = validateTimeRange(effectiveIn, effectiveOut, isOvernight)
            if (rangeError != null) return rangeError
        }

        if (input.correctionType == AttendanceCorrectionType.INCORRECT_STATUS && input.requestedStatus == null) {
            return "Select the requested attendance status."
        }
        if (input.correctionType == AttendanceCorrectionType.WRONG_SHIFT_REFERENCE && input.requestedShiftId.isBlank()) {
            return "Select the correct shift assignment reference."
        }

        return null
    }

    /**
     * Validates local HH:mm check-in and check-out range.
     * Supports overnight shifts (e.g. 22:00 → 06:00 next day).
     */
    fun validateTimeRange(checkInLocal: String, checkOutLocal: String, overnight: Boolean): String? {
        val inMin = parseMinutesOfDay(checkInLocal) ?: return "Invalid Check In time format (HH:mm)."
        val outMin = parseMinutesOfDay(checkOutLocal) ?: return "Invalid Check Out time format (HH:mm)."
        return if (overnight) {
            val duration = if (outMin > inMin) outMin - inMin else (1440 - inMin) + outMin
            if (duration <= 0 || duration > 16 * 60) {
                "Overnight shift duration must be between 1 minute and 16 hours."
            } else null
        } else {
            if (outMin <= inMin) {
                "Check Out time cannot be earlier than or equal to Check In time."
            } else null
        }
    }

    fun calculateDurationMinutes(checkInLocal: String, checkOutLocal: String, overnight: Boolean): Int {
        val inMin = parseMinutesOfDay(checkInLocal) ?: return 0
        val outMin = parseMinutesOfDay(checkOutLocal) ?: return 0
        return if (overnight) {
            if (outMin >= inMin) outMin - inMin else (1440 - inMin) + outMin
        } else {
            (outMin - inMin).coerceAtLeast(0)
        }
    }

    fun isValidTransition(
        from: AttendanceCorrectionStatus,
        to: AttendanceCorrectionStatus,
    ): Boolean = when (from) {
        AttendanceCorrectionStatus.DRAFT -> to in setOf(
            AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
            AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
            AttendanceCorrectionStatus.CANCELLED,
        )
        AttendanceCorrectionStatus.PENDING_HR_VERIFICATION -> to in setOf(
            AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
            AttendanceCorrectionStatus.APPROVED,
            AttendanceCorrectionStatus.REJECTED,
            AttendanceCorrectionStatus.CANCELLED,
        )
        AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL -> to in setOf(
            AttendanceCorrectionStatus.APPROVED,
            AttendanceCorrectionStatus.REJECTED,
            AttendanceCorrectionStatus.CANCELLED,
        )
        AttendanceCorrectionStatus.APPROVED -> to in setOf(
            AttendanceCorrectionStatus.APPLYING,
            AttendanceCorrectionStatus.REJECTED,
        )
        AttendanceCorrectionStatus.APPLYING -> to in setOf(
            AttendanceCorrectionStatus.APPLIED,
            AttendanceCorrectionStatus.FAILED,
        )
        AttendanceCorrectionStatus.FAILED -> to in setOf(
            AttendanceCorrectionStatus.APPLYING,
            AttendanceCorrectionStatus.REJECTED,
        )
        AttendanceCorrectionStatus.APPLIED,
        AttendanceCorrectionStatus.REJECTED,
        AttendanceCorrectionStatus.CANCELLED,
        -> false
    }

    fun canHrVerifyOrApprove(
        request: AttendanceCorrectionRequest,
        actorUid: String,
        role: UserRole,
        canManageAttendance: Boolean,
        requireSeparationOfDuties: Boolean,
    ): String? {
        if (role != UserRole.HR_MANAGER || !canManageAttendance) {
            return "HR attendance management permission is required."
        }
        if (request.employeeUserId == actorUid) {
            return "Self-approval is strictly blocked."
        }
        if (requireSeparationOfDuties && request.submittedByUid == actorUid) {
            return "Separation of duties prevents the request creator from approving it."
        }
        if (request.parsedStatus() != AttendanceCorrectionStatus.PENDING_HR_VERIFICATION) {
            return "Request is not awaiting HR verification."
        }
        return null
    }

    fun canAdminApprove(
        request: AttendanceCorrectionRequest,
        actorUid: String,
        role: UserRole,
        requireSeparationOfDuties: Boolean,
    ): String? {
        if (role != UserRole.HOSPITAL_ADMIN) {
            return "Hospital Admin role is required for final approval."
        }
        if (request.employeeUserId == actorUid) {
            return "Self-approval is strictly blocked."
        }
        if (requireSeparationOfDuties && request.submittedByUid == actorUid) {
            return "Separation of duties prevents the request creator from approving it."
        }
        if (request.parsedStatus() !in setOf(
                AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
                AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
            )
        ) {
            return "Request is not awaiting approval."
        }
        if (request.parsedApprovalMode() == CorrectionApprovalMode.HR_THEN_ADMIN &&
            request.parsedStatus() == AttendanceCorrectionStatus.PENDING_HR_VERIFICATION
        ) {
            return "HR verification must be completed before Admin approval under HR → Admin workflow."
        }
        return null
    }

    fun canReject(
        request: AttendanceCorrectionRequest,
        actorUid: String,
        role: UserRole,
        canManageAttendance: Boolean,
        remarks: String,
    ): String? {
        if (request.parsedStatus().isTerminal() || request.parsedStatus() == AttendanceCorrectionStatus.APPLYING) {
            return "This request can no longer be rejected."
        }
        if (request.employeeUserId == actorUid) {
            return "Employees cannot reject their own request; cancel it instead."
        }
        val authorized = role == UserRole.HOSPITAL_ADMIN || (role == UserRole.HR_MANAGER && canManageAttendance)
        if (!authorized) return "Not authorized to reject attendance corrections."
        if (remarks.trim().length < 3) return "Rejection remarks are mandatory (at least 3 characters)."
        return null
    }

    fun canCancel(
        request: AttendanceCorrectionRequest,
        actorUid: String,
        allowEmployeeCancelPending: Boolean,
    ): String? {
        if (!allowEmployeeCancelPending) return "Hospital policy disables cancelling submitted requests."
        if (request.employeeUserId != actorUid && request.submittedByUid != actorUid) {
            return "You can only cancel your own correction request."
        }
        if (!request.parsedStatus().isPendingReview() && request.parsedStatus() != AttendanceCorrectionStatus.DRAFT) {
            return "Only pending requests can be cancelled."
        }
        return null
    }

    fun canApply(request: AttendanceCorrectionRequest): String? = when (request.parsedStatus()) {
        AttendanceCorrectionStatus.APPROVED, AttendanceCorrectionStatus.FAILED -> null
        AttendanceCorrectionStatus.APPLIED -> "Duplicate application blocked: correction is already APPLIED."
        AttendanceCorrectionStatus.APPLYING -> "Correction is currently being applied."
        else -> "Only APPROVED (or FAILED retry) corrections can be applied to attendance."
    }

    fun nextStatusOnHrAction(mode: CorrectionApprovalMode): AttendanceCorrectionStatus = when (mode) {
        CorrectionApprovalMode.HR_ONLY -> AttendanceCorrectionStatus.APPROVED
        CorrectionApprovalMode.HR_THEN_ADMIN -> AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL
        CorrectionApprovalMode.ADMIN_ONLY -> AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL
    }

    /**
     * Checks whether any payroll record for the correction's month is finalized (PAID or LOCKED).
     * Never mutates finalized payroll; caller creates a PayrollAdjustmentRef instead.
     */
    fun findFinalizedPayroll(
        payrollRecords: List<PayrollRecord>,
        employeeId: String,
        attendanceDateIso: String,
    ): PayrollRecord? {
        val period = attendanceDateIso.take(7) // YYYY-MM
        if (period.length != 7) return null
        return payrollRecords.firstOrNull {
            it.employeeId == employeeId &&
                it.periodMonth == period &&
                it.parsedStatus() in setOf(PayrollStatus.PAID, PayrollStatus.LOCKED)
        }
    }

    fun buildMetrics(requests: List<AttendanceCorrectionRequest>): CorrectionDashboardMetrics =
        CorrectionDashboardMetrics(
            totalRequests = requests.size,
            pendingHrVerification = requests.count { it.parsedStatus() == AttendanceCorrectionStatus.PENDING_HR_VERIFICATION },
            pendingAdminApproval = requests.count { it.parsedStatus() == AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL },
            approved = requests.count { it.parsedStatus() == AttendanceCorrectionStatus.APPROVED },
            rejected = requests.count { it.parsedStatus() == AttendanceCorrectionStatus.REJECTED },
            applied = requests.count { it.parsedStatus() == AttendanceCorrectionStatus.APPLIED },
            failed = requests.count { it.parsedStatus() == AttendanceCorrectionStatus.FAILED },
        )

    fun buildReport(
        type: CorrectionReportType,
        requests: List<AttendanceCorrectionRequest>,
    ): List<CorrectionReportRow> {
        val filtered = when (type) {
            CorrectionReportType.PENDING -> requests.filter { it.parsedStatus().isPendingReview() }
            CorrectionReportType.REJECTED -> requests.filter { it.parsedStatus() == AttendanceCorrectionStatus.REJECTED }
            CorrectionReportType.APPLIED -> requests.filter { it.parsedStatus() == AttendanceCorrectionStatus.APPLIED }
            else -> requests
        }
        val grouped = when (type) {
            CorrectionReportType.EMPLOYEE_WISE -> filtered.groupBy { "${it.employeeName} (${it.employeeCode})" }
            CorrectionReportType.DEPARTMENT_WISE -> filtered.groupBy { it.departmentName?.ifBlank { "Unassigned" } ?: "Unassigned" }
            CorrectionReportType.MONTHLY -> filtered.groupBy { it.attendanceDate.take(7).ifBlank { "Unknown" } }
            CorrectionReportType.PENDING,
            CorrectionReportType.REJECTED,
            CorrectionReportType.APPLIED,
            -> filtered.groupBy { it.parsedType().label }
        }
        return grouped.entries.map { (label, list) ->
            CorrectionReportRow(
                groupLabel = label,
                count = list.size,
                pendingCount = list.count { it.parsedStatus().isPendingReview() },
                appliedCount = list.count { it.parsedStatus() == AttendanceCorrectionStatus.APPLIED },
                rejectedCount = list.count { it.parsedStatus() == AttendanceCorrectionStatus.REJECTED },
            )
        }.sortedByDescending { it.count }
    }

    fun buildCsv(requests: List<AttendanceCorrectionRequest>): String {
        val sb = StringBuilder()
        sb.appendLine("requestId,employeeCode,employeeName,department,attendanceDate,correctionType,originalCheckIn,requestedCheckIn,originalCheckOut,requestedCheckOut,originalStatus,requestedStatus,supportingDocStatus,requestStatus,payrollImpact,validationStatus,reason")
        for (r in requests) {
            sb.appendLine(
                listOf(
                    r.id,
                    r.employeeCode,
                    r.employeeName,
                    r.departmentName.orEmpty(),
                    r.attendanceDate,
                    r.correctionType,
                    r.originalCheckIn.orEmpty(),
                    r.requestedCheckIn.orEmpty(),
                    r.originalCheckOut.orEmpty(),
                    r.requestedCheckOut.orEmpty(),
                    r.originalAttendanceStatus,
                    r.requestedAttendanceStatus.orEmpty(),
                    r.supportingDocumentStatus,
                    r.requestStatus,
                    r.payrollImpactStatus,
                    r.validationStatus,
                    r.reason,
                ).joinToString(",") { sanitizeCsvCell(it) },
            )
        }
        return sb.toString()
    }

    fun sanitizeCsvCell(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        val neutralized = if (escaped.isNotEmpty() && escaped[0] in charArrayOf('=', '+', '-', '@')) {
            "'$escaped"
        } else escaped
        return "\"$neutralized\""
    }

    fun localDateAndTimeToEpochMs(dateIso: String, timeLocal: String, timezoneId: String, addDays: Int = 0): Long? =
        runCatching {
            val tz = safeTimeZone(timezoneId)
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
                timeZone = tz
                isLenient = false
            }
            val parsed = fmt.parse("$dateIso $timeLocal") ?: return null
            parsed.time + addDays * 86_400_000L
        }.getOrNull()

    fun formatTimestampLocal(date: Date?, timezoneId: String): String? {
        if (date == null) return null
        val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = safeTimeZone(timezoneId) }
        return fmt.format(date)
    }

    private fun parseMinutesOfDay(timeLocal: String): Int? {
        val trimmed = timeLocal.trim()
        if (!TIME_24H_REGEX.matches(trimmed)) return null
        val parts = trimmed.split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }

    private fun safeTimeZone(id: String): TimeZone {
        val clean = id.trim()
        return if (clean.isNotBlank() && TimeZone.getAvailableIDs().any { it == clean }) {
            TimeZone.getTimeZone(clean)
        } else {
            TimeZone.getTimeZone("Asia/Kolkata")
        }
    }
}
