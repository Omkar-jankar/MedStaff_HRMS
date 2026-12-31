package com.example.domain.usecase

import com.example.models.AttendanceDashboardMetrics
import com.example.models.AttendanceLocationConfig
import com.example.models.AttendanceLocationFormInput
import com.example.models.AttendanceRecordStatus
import com.example.models.Employee
import com.example.models.GeofenceEvaluation
import com.example.models.GpsAttendanceRecord
import com.example.models.LocationReading
import com.example.models.OutdoorDutyFormInput
import com.example.models.OutdoorDutyRequest
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.ShiftTimingEvaluation
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure domain validation, Haversine geofencing, shift timing (including overnight),
 * risk indicators, and CSV export helpers for Phase 16 Attendance Management.
 */
object AttendancePolicy {

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val MAX_FUTURE_CLOCK_SKEW_MS = 60_000L
    private val DATE_ISO_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val TIME_24H_REGEX = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun isValidCoordinate(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0

    fun validateLocationConfig(input: AttendanceLocationFormInput): Result<AttendanceLocationConfig> {
        val name = input.name.trim()
        if (name.length < 2 || name.length > 100) {
            return Result.failure(IllegalArgumentException("Location name must be between 2 and 100 characters."))
        }
        val lat = input.latitudeText.trim().toDoubleOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid latitude (-90 to 90)."))
        val lon = input.longitudeText.trim().toDoubleOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid longitude (-180 to 180)."))
        if (!isValidCoordinate(lat, lon)) {
            return Result.failure(IllegalArgumentException("Coordinates must be within valid latitude (-90..90) and longitude (-180..180) bounds."))
        }
        val radius = input.geofenceRadiusMetersText.trim().toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid geofence radius in meters (10–10000)."))
        if (radius !in 10..10_000) {
            return Result.failure(IllegalArgumentException("Geofence radius must be between 10 and 10000 meters."))
        }
        val maxAccuracy = input.maxAccuracyMetersText.trim().toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid accuracy threshold in meters (1–500)."))
        if (maxAccuracy !in 1..500) {
            return Result.failure(IllegalArgumentException("Location accuracy threshold must be between 1 and 500 meters."))
        }
        val maxAge = input.maxLocationAgeSecondsText.trim().toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Enter a valid freshness limit in seconds (5–300)."))
        if (maxAge !in 5..300) {
            return Result.failure(IllegalArgumentException("Location freshness limit must be between 5 and 300 seconds."))
        }
        if (!TIME_24H_REGEX.matches(input.operatingStartLocal.trim()) ||
            !TIME_24H_REGEX.matches(input.operatingEndLocal.trim())
        ) {
            return Result.failure(IllegalArgumentException("Operating hours must use 24-hour HH:mm format."))
        }
        val tz = input.hospitalTimezone.trim()
        if (tz.isBlank() || TimeZone.getAvailableIDs().none { it == tz }) {
            return Result.failure(IllegalArgumentException("Enter a valid hospital timezone ID."))
        }
        return Result.success(
            AttendanceLocationConfig(
                name = name,
                addressLabel = input.addressLabel.trim(),
                latitude = lat,
                longitude = lon,
                geofenceRadiusMeters = radius,
                maxAccuracyMeters = maxAccuracy,
                maxLocationAgeSeconds = maxAge,
                requireLiveSelfie = input.requireLiveSelfie,
                blockMockLocations = input.blockMockLocations,
                allowOutdoorDuty = input.allowOutdoorDuty,
                operatingStartLocal = input.operatingStartLocal.trim(),
                operatingEndLocal = input.operatingEndLocal.trim(),
                hospitalTimezone = tz,
            ),
        )
    }

    /**
     * Evaluates a device GPS reading against all active configured hospital locations.
     * Rejects unconfigured hospitals, invalid coordinates, stale timestamps, inaccurate fixes,
     * mock locations (when blocked), and readings outside the geofence radius.
     */
    fun evaluateGeofence(
        reading: LocationReading?,
        activeLocations: List<AttendanceLocationConfig>,
        nowEpochMs: Long,
    ): GeofenceEvaluation {
        val operational = activeLocations.filter { it.isOperational() }
        if (operational.isEmpty()) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "Hospital attendance location is not configured. Ask Hospital Admin to configure GPS geofencing first.",
            )
        }
        if (reading == null) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "Current device location is unavailable. Enable GPS and try again.",
            )
        }
        if (!isValidCoordinate(reading.latitude, reading.longitude)) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "Invalid GPS coordinates received.",
            )
        }

        val riskFlags = collectRiskFlags(reading, nowEpochMs)
        if (!reading.accuracyMeters.isFinite() || reading.accuracyMeters <= 0f) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "GPS accuracy reading is invalid.",
                riskFlags = riskFlags + "INVALID_ACCURACY",
            )
        }

        val deltaMs = nowEpochMs - reading.timestampEpochMs
        if (deltaMs < -MAX_FUTURE_CLOCK_SKEW_MS) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "GPS timestamp is ahead of device clock (possible clock tampering).",
                riskFlags = riskFlags + "FUTURE_GPS_TIMESTAMP",
            )
        }
        val ageSeconds = (deltaMs.coerceAtLeast(0L)) / 1000L

        var nearest: AttendanceLocationConfig = operational.first()
        var nearestDist = Double.MAX_VALUE
        for (loc in operational) {
            val d = distanceMeters(reading.latitude, reading.longitude, loc.latitude, loc.longitude)
            if (d < nearestDist) {
                nearestDist = d
                nearest = loc
            }
        }

        if (reading.isMockLocation && nearest.blockMockLocations) {
            return GeofenceEvaluation(
                isValid = false,
                distanceMeters = nearestDist,
                locationAgeSeconds = ageSeconds,
                matchedLocation = nearest,
                failureReason = "Mock/simulated location detected. Disable mock location apps to record attendance.",
                riskFlags = (riskFlags + "MOCK_LOCATION_BLOCKED").distinct(),
            )
        }
        if (ageSeconds > nearest.maxLocationAgeSeconds) {
            return GeofenceEvaluation(
                isValid = false,
                distanceMeters = nearestDist,
                locationAgeSeconds = ageSeconds,
                matchedLocation = nearest,
                failureReason = "GPS location is stale (${ageSeconds}s old, max ${nearest.maxLocationAgeSeconds}s). Capture a fresh reading.",
                riskFlags = (riskFlags + "STALE_GPS").distinct(),
            )
        }
        if (reading.accuracyMeters > nearest.maxAccuracyMeters) {
            return GeofenceEvaluation(
                isValid = false,
                distanceMeters = nearestDist,
                locationAgeSeconds = ageSeconds,
                matchedLocation = nearest,
                failureReason = "GPS accuracy is too low (${reading.accuracyMeters.toInt()}m, max ${nearest.maxAccuracyMeters}m). Move to an open area and retry.",
                riskFlags = (riskFlags + "LOW_ACCURACY").distinct(),
            )
        }
        if (nearestDist > nearest.geofenceRadiusMeters) {
            return GeofenceEvaluation(
                isValid = false,
                distanceMeters = nearestDist,
                locationAgeSeconds = ageSeconds,
                matchedLocation = nearest,
                failureReason = "Outside hospital geofence (${nearestDist.toInt()}m away, allowed ${nearest.geofenceRadiusMeters}m at ${nearest.name}).",
                riskFlags = (riskFlags + "OUTSIDE_GEOFENCE").distinct(),
            )
        }

        return GeofenceEvaluation(
            isValid = true,
            distanceMeters = nearestDist,
            locationAgeSeconds = ageSeconds,
            matchedLocation = nearest,
            riskFlags = riskFlags,
        )
    }

    /** Validates freshness/accuracy/coordinates for Outdoor Duty (no hospital geofence distance gate). */
    fun evaluateOutdoorDutyLocation(
        reading: LocationReading?,
        maxAccuracyMeters: Int,
        maxAgeSeconds: Int,
        blockMockLocations: Boolean,
        nowEpochMs: Long,
    ): GeofenceEvaluation {
        if (reading == null) {
            return GeofenceEvaluation(isValid = false, failureReason = "Current device location is unavailable.")
        }
        if (!isValidCoordinate(reading.latitude, reading.longitude)) {
            return GeofenceEvaluation(isValid = false, failureReason = "Invalid GPS coordinates received.")
        }
        val riskFlags = collectRiskFlags(reading, nowEpochMs)
        val deltaMs = nowEpochMs - reading.timestampEpochMs
        if (deltaMs < -MAX_FUTURE_CLOCK_SKEW_MS) {
            return GeofenceEvaluation(
                isValid = false,
                failureReason = "GPS timestamp is ahead of device clock.",
                riskFlags = (riskFlags + "FUTURE_GPS_TIMESTAMP").distinct(),
            )
        }
        val ageSeconds = (deltaMs.coerceAtLeast(0L)) / 1000L
        if (reading.isMockLocation && blockMockLocations) {
            return GeofenceEvaluation(
                isValid = false,
                locationAgeSeconds = ageSeconds,
                failureReason = "Mock/simulated location detected.",
                riskFlags = (riskFlags + "MOCK_LOCATION_BLOCKED").distinct(),
            )
        }
        if (ageSeconds > maxAgeSeconds) {
            return GeofenceEvaluation(
                isValid = false,
                locationAgeSeconds = ageSeconds,
                failureReason = "GPS location is stale (${ageSeconds}s old, max ${maxAgeSeconds}s).",
                riskFlags = (riskFlags + "STALE_GPS").distinct(),
            )
        }
        if (!reading.accuracyMeters.isFinite() || reading.accuracyMeters <= 0f || reading.accuracyMeters > maxAccuracyMeters) {
            return GeofenceEvaluation(
                isValid = false,
                locationAgeSeconds = ageSeconds,
                failureReason = "GPS accuracy is too low (${reading.accuracyMeters.toInt()}m, max ${maxAccuracyMeters}m).",
                riskFlags = (riskFlags + "LOW_ACCURACY").distinct(),
            )
        }
        return GeofenceEvaluation(
            isValid = true,
            locationAgeSeconds = ageSeconds,
            riskFlags = riskFlags,
        )
    }

    /**
     * Collects best-effort risk indicators. These signals are NOT unbypassable security guarantees;
     * authoritative verification requires a trusted backend / Play Integrity attestation service.
     */
    fun collectRiskFlags(reading: LocationReading, nowEpochMs: Long): List<String> {
        val flags = mutableListOf<String>()
        if (reading.isMockLocation) flags += "MOCK_LOCATION_DETECTED"
        if (reading.accuracyMeters in 0.01f..0.5f) flags += "SYNTHETIC_PRECISION_RISK"
        if (reading.timestampEpochMs - nowEpochMs > 30_000L) flags += "CLOCK_SKEW_RISK"
        return flags
    }

    fun validateOutdoorDutyForm(input: OutdoorDutyFormInput): String? {
        if (!DATE_ISO_REGEX.matches(input.dutyDateIso.trim())) return "Enter a valid duty date (YYYY-MM-DD)."
        if (!TIME_24H_REGEX.matches(input.plannedStartLocal.trim())) return "Enter planned start time (HH:mm)."
        if (!TIME_24H_REGEX.matches(input.plannedEndLocal.trim())) return "Enter planned end time (HH:mm)."
        if (input.destination.trim().length < 2) return "Destination is required."
        if (input.reason.trim().length < 3) return "Reason must be at least 3 characters."
        if (input.workDescription.trim().length < 5) return "Work description must be at least 5 characters."
        return null
    }

    fun validateCheckInEligibility(
        employee: Employee?,
        hospitalId: String,
        existingRecordForDate: GpsAttendanceRecord?,
        hasLiveSelfie: Boolean,
        requireLiveSelfie: Boolean,
    ): String? {
        if (employee == null) return "Employee profile not found for this session."
        if (employee.hospitalId != hospitalId) return "Cross-hospital attendance is blocked."
        if (!employee.isRecordActive()) return "Inactive employees cannot record attendance."
        if (existingRecordForDate != null && existingRecordForDate.hasCheckIn()) {
            return "Duplicate Check In blocked: you have already checked in for ${existingRecordForDate.effectiveDateIso()}."
        }
        if (requireLiveSelfie && !hasLiveSelfie) {
            return "A live in-app selfie capture is required before submitting attendance."
        }
        return null
    }

    fun validateCheckOutEligibility(
        employee: Employee?,
        hospitalId: String,
        existingRecord: GpsAttendanceRecord?,
        hasLiveSelfie: Boolean,
        requireLiveSelfie: Boolean,
    ): String? {
        if (employee == null) return "Employee profile not found for this session."
        if (employee.hospitalId != hospitalId) return "Cross-hospital attendance is blocked."
        if (!employee.isRecordActive()) return "Inactive employees cannot record attendance."
        if (existingRecord == null || !existingRecord.hasCheckIn()) {
            return "Check Out blocked: no valid Check In found for this shift."
        }
        if (existingRecord.hasCheckOut()) {
            return "Duplicate Check Out blocked: already checked out."
        }
        if (requireLiveSelfie && !hasLiveSelfie) {
            return "A live in-app selfie capture is required before submitting Check Out."
        }
        return null
    }

    fun canReviewOutdoorDuty(request: OutdoorDutyRequest, reviewerUid: String): Boolean =
        request.isPending() &&
            reviewerUid.isNotBlank() &&
            request.employeeUserId != reviewerUid

    fun rejectGalleryUploadMessage(): String =
        "Gallery uploads are disabled for attendance security. Capture a live selfie using the in-app camera."

    fun resolveTodayIso(timezoneId: String, nowEpochMs: Long = System.currentTimeMillis()): String {
        val tz = safeTimeZone(timezoneId)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
        return fmt.format(Date(nowEpochMs))
    }

    fun shiftDateIso(dateIso: String, deltaDays: Int, timezoneId: String): String {
        val tz = safeTimeZone(timezoneId)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }
        val cal = Calendar.getInstance(tz)
        cal.time = fmt.parse(dateIso) ?: return dateIso
        cal.add(Calendar.DAY_OF_YEAR, deltaDays)
        return fmt.format(cal.time)
    }

    /**
     * Resolves the employee's active shift assignment for [dateIso], also handling an active
     * overnight shift from the previous calendar day when checking out the next morning.
     */
    fun resolveShiftForDate(
        assignments: List<ShiftAssignment>,
        shifts: List<ShiftDefinition>,
        employeeId: String,
        dateIso: String,
        timezoneId: String,
    ): Pair<ShiftAssignment?, ShiftDefinition?> {
        val activeForEmp = assignments.filter { it.employeeId == employeeId && it.isActive() }
        val direct = activeForEmp.firstOrNull { dateIso in it.startDateIso..it.endDateIso }
        if (direct != null) {
            return direct to shifts.firstOrNull { it.id == direct.shiftId }
        }
        val prevDate = shiftDateIso(dateIso, -1, timezoneId)
        val overnightPrev = activeForEmp.firstOrNull {
            it.overnight && prevDate in it.startDateIso..it.endDateIso
        }
        if (overnightPrev != null) {
            return overnightPrev to shifts.firstOrNull { it.id == overnightPrev.shiftId }
        }
        return null to null
    }

    /**
     * Calculates late arrival (after grace period) and working duration across both
     * same-day and overnight shifts. Never applies automatic salary deductions.
     */
    fun evaluateShiftTiming(
        checkInEpochMs: Long,
        checkOutEpochMs: Long?,
        attendanceDateIso: String,
        shift: ShiftDefinition?,
        assignment: ShiftAssignment?,
        timezoneId: String,
    ): ShiftTimingEvaluation {
        val tz = safeTimeZone(timezoneId)
        val startLocal = shift?.startTimeLocal?.takeIf { it.isNotBlank() }
            ?: assignment?.startTimeLocal?.takeIf { it.isNotBlank() }
        val graceMinutes = shift?.gracePeriodMinutes ?: 0
        val halfDayMinutes = (shift?.halfDayWorkingHoursMinutes ?: 0).takeIf { it > 0 }
            ?: (shift?.minWorkingHoursMinutes?.div(2) ?: 0)
        val lateThresholdMinutes = shift?.lateMarkThresholdMinutes ?: 0

        val lateMinutes = if (startLocal != null) {
            val scheduledStartMs = localDateTimeToEpochMs(attendanceDateIso, startLocal, tz)
            if (scheduledStartMs != null) {
                val rawLate = ((checkInEpochMs - scheduledStartMs) / 60_000L).toInt()
                if (rawLate > graceMinutes) rawLate - graceMinutes else 0
            } else 0
        } else 0

        val workingMinutes = if (checkOutEpochMs != null && checkOutEpochMs > checkInEpochMs) {
            ((checkOutEpochMs - checkInEpochMs) / 60_000L).toInt()
        } else 0

        val suggestedStatus = when {
            checkOutEpochMs == null -> AttendanceRecordStatus.INCOMPLETE
            halfDayMinutes > 0 && workingMinutes < halfDayMinutes -> AttendanceRecordStatus.HALF_DAY
            lateMinutes > 0 && (lateThresholdMinutes == 0 || lateMinutes >= lateThresholdMinutes) -> AttendanceRecordStatus.LATE
            else -> AttendanceRecordStatus.PRESENT
        }

        return ShiftTimingEvaluation(
            attendanceDateIso = attendanceDateIso,
            lateMinutes = lateMinutes,
            workingMinutes = workingMinutes,
            suggestedStatus = suggestedStatus,
        )
    }

    fun buildDashboardMetrics(
        employees: List<Employee>,
        recordsForDate: List<GpsAttendanceRecord>,
        outdoorDutyRequests: List<OutdoorDutyRequest>,
    ): AttendanceDashboardMetrics {
        val activeEmployees = employees.filter { it.isRecordActive() }
        val checkedInEmpIds = recordsForDate.filter { it.hasCheckIn() }.map { it.employeeId }.toSet()
        val presentToday = recordsForDate.count {
            it.parsedAttendanceStatus() in setOf(AttendanceRecordStatus.PRESENT, AttendanceRecordStatus.LATE, AttendanceRecordStatus.HALF_DAY)
        }
        val lateToday = recordsForDate.count {
            it.parsedAttendanceStatus() == AttendanceRecordStatus.LATE || it.lateMinutes > 0
        }
        val incompleteToday = recordsForDate.count {
            it.parsedAttendanceStatus() == AttendanceRecordStatus.INCOMPLETE || (it.hasCheckIn() && !it.hasCheckOut())
        }
        val pendingValidation = recordsForDate.count {
            it.parsedAttendanceStatus() == AttendanceRecordStatus.PENDING_VALIDATION
        }
        val absentToday = (activeEmployees.size - checkedInEmpIds.size).coerceAtLeast(0)
        val pendingOutdoor = outdoorDutyRequests.count { it.isPending() }

        val byDept = recordsForDate.groupBy { it.departmentName?.ifBlank { "Unassigned" } ?: "Unassigned" }
            .mapValues { it.value.size }
        val byShift = recordsForDate.groupBy { it.shiftName?.ifBlank { "No Shift" } ?: "No Shift" }
            .mapValues { it.value.size }

        return AttendanceDashboardMetrics(
            totalEmployees = activeEmployees.size,
            presentToday = presentToday,
            absentToday = absentToday,
            lateToday = lateToday,
            incompleteToday = incompleteToday,
            pendingValidation = pendingValidation,
            pendingOutdoorDuty = pendingOutdoor,
            byDepartment = byDept,
            byShift = byShift,
        )
    }

    fun buildAttendanceCsv(records: List<GpsAttendanceRecord>): String {
        val sb = StringBuilder()
        sb.appendLine("attendanceId,date,employeeCode,employeeName,department,shift,status,validationStatus,checkInDistanceM,checkOutDistanceM,lateMinutes,workingMinutes,checkInSelfieStatus,checkOutSelfieStatus")
        for (r in records) {
            sb.appendLine(
                listOf(
                    r.id,
                    r.effectiveDateIso(),
                    r.employeeCode,
                    r.employeeName,
                    r.departmentName.orEmpty(),
                    r.shiftName.orEmpty(),
                    r.parsedAttendanceStatus().name,
                    r.parsedValidationStatus().name,
                    r.checkInDistance?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    r.checkOutDistance?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    r.lateMinutes.toString(),
                    r.workingMinutes.toString(),
                    r.checkInSelfieStatus,
                    r.checkOutSelfieStatus,
                ).joinToString(",") { sanitizeCsvCell(it) },
            )
        }
        return sb.toString()
    }

    private fun sanitizeCsvCell(value: String): String {
        val trimmed = value.replace("\"", "\"\"")
        val neutralized = if (trimmed.isNotEmpty() && trimmed[0] in charArrayOf('=', '+', '-', '@')) {
            "'$trimmed"
        } else trimmed
        return "\"$neutralized\""
    }

    private fun localDateTimeToEpochMs(dateIso: String, timeLocal: String, tz: TimeZone): Long? = runCatching {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = tz
            isLenient = false
        }
        fmt.parse("$dateIso $timeLocal")?.time
    }.getOrNull()

    private fun safeTimeZone(id: String): TimeZone {
        val clean = id.trim()
        return if (clean.isNotBlank() && TimeZone.getAvailableIDs().any { it == clean }) {
            TimeZone.getTimeZone(clean)
        } else {
            TimeZone.getTimeZone("Asia/Kolkata")
        }
    }

    fun formatDuration(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    fun makeIdempotencyKey(hospitalId: String, employeeId: String, dateIso: String, action: String): String =
        "att_${hospitalId}_${employeeId}_${dateIso}_${action}".replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
}
