package com.example.domain.usecase

import com.example.models.JoiningChecklistTemplate
import com.example.models.JoiningProbationDashboardStats
import com.example.models.JoiningRecord
import com.example.models.JoiningReportFilter
import com.example.models.MonthlyJoiningProbationSummary
import com.example.models.ProbationConfirmationInput
import com.example.models.ProbationExtensionInput
import com.example.models.ProbationPolicy
import com.example.models.ProbationRecord
import com.example.models.ProbationReviewInput
import com.example.models.ProbationStatus
import com.example.models.UserRole
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import java.util.Locale

data class SimpleIsoDate(
    val year: Int,
    val month: Int,
    val day: Int,
) : Comparable<SimpleIsoDate> {
    override fun compareTo(other: SimpleIsoDate): Int {
        if (year != other.year) return year - other.year
        if (month != other.month) return month - other.month
        return day - other.day
    }

    fun toIsoString(): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    fun toYearMonth(): String =
        String.format(Locale.US, "%04d-%02d", year, month)
}

data class PolicyValidationResult(
    val isValid: Boolean,
    val error: String? = null,
)

/**
 * Pure domain date calculation, policy validation, reporting, and RBAC engine for Phase 10.
 *
 * API-24 safe Gregorian arithmetic with full leap-year & month-end clamping support.
 * Key invariants:
 * - Never auto-confirms an employee when expected confirmation date passes.
 * - Never auto-extends probation.
 * - Enforces hospital probation policy limits for extensions.
 * - Reuses existing Phase 6 `HrPermissionKey.EMPLOYEE_PROFILE_MGMT` without adding auto-granted permissions.
 */
object JoiningProbationPolicy {

    private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 0
    }

    fun parseIsoDate(raw: String?): SimpleIsoDate? {
        val trimmed = raw?.trim().orEmpty()
        val match = ISO_DATE_REGEX.matchEntire(trimmed) ?: return null
        val y = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        val d = match.groupValues[3].toIntOrNull() ?: return null
        if (y !in 1950..2100 || m !in 1..12) return null
        val maxD = daysInMonth(y, m)
        if (d !in 1..maxD) return null
        return SimpleIsoDate(y, m, d)
    }

    fun isValidIsoDate(raw: String?): Boolean = parseIsoDate(raw) != null

    /**
     * Adds [months] to [date] using strict Gregorian month-end clamping:
     * - 2024-01-31 + 1m -> 2024-02-29 (leap year)
     * - 2023-01-31 + 1m -> 2023-02-28 (non-leap year)
     * - 2024-02-29 + 12m -> 2025-02-28
     * - 2024-05-31 + 1m -> 2024-06-30
     */
    fun addMonths(date: SimpleIsoDate, months: Int): SimpleIsoDate {
        require(months >= 0) { "Months to add must be non-negative." }
        val totalMonths = (date.year * 12) + (date.month - 1) + months
        val targetYear = totalMonths / 12
        val targetMonth = (totalMonths % 12) + 1
        val clampedDay = date.day.coerceAtMost(daysInMonth(targetYear, targetMonth))
        return SimpleIsoDate(targetYear, targetMonth, clampedDay)
    }

    fun addMonthsIso(startDateIso: String, months: Int): String? {
        val start = parseIsoDate(startDateIso) ?: return null
        if (months < 0) return null
        return addMonths(start, months).toIsoString()
    }

    /** Exact days from epoch using Howard Hinnant's civil_from_days/days_from_civil algorithm. */
    fun toEpochDay(date: SimpleIsoDate): Long {
        val y = date.year.toLong() - if (date.month <= 2) 1L else 0L
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val m = date.month.toLong()
        val doy = (153 * (m + if (m > 2) -3 else 9) + 2) / 5 + date.day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    fun daysBetweenIso(fromIso: String, toIso: String): Long? {
        val a = parseIsoDate(fromIso) ?: return null
        val b = parseIsoDate(toIso) ?: return null
        return toEpochDay(b) - toEpochDay(a)
    }

    /**
     * Evaluates whether a probation record is due for confirmation review as of [todayIso].
     * IMPORTANT: Does NOT automatically confirm or mutate status!
     */
    fun isConfirmationDue(record: ProbationRecord, todayIso: String): Boolean {
        val status = record.parsedStatus()
        if (status == ProbationStatus.CONFIRMED || status == ProbationStatus.NOT_APPLICABLE || status == ProbationStatus.NOT_STARTED) {
            return false
        }
        val expected = parseIsoDate(record.currentExpectedConfirmationDateIso) ?: return false
        val today = parseIsoDate(todayIso) ?: return false
        return today >= expected
    }

    fun isReviewUpcoming(record: ProbationRecord, policy: ProbationPolicy, todayIso: String): Boolean {
        val status = record.parsedStatus()
        if (status != ProbationStatus.IN_PROGRESS && status != ProbationStatus.EXTENDED) return false
        val daysLeft = daysBetweenIso(todayIso, record.currentExpectedConfirmationDateIso) ?: return false
        return daysLeft in 0..policy.reminderDaysBeforeConfirmation.toLong()
    }

    fun validateProbationPolicy(policy: ProbationPolicy): PolicyValidationResult = when {
        policy.defaultDurationMonths !in 1..36 ->
            PolicyValidationResult(false, "Default probation duration must be between 1 and 36 months.")
        policy.maxExtensionMonths !in 0..24 ->
            PolicyValidationResult(false, "Maximum extension duration must be between 0 and 24 months.")
        policy.maxExtensionCount !in 0..10 ->
            PolicyValidationResult(false, "Maximum number of extensions must be between 0 and 10.")
        policy.reminderDaysBeforeConfirmation !in 1..90 ->
            PolicyValidationResult(false, "Reminder days must be between 1 and 90.")
        else -> PolicyValidationResult(true)
    }

    fun validateProbationReview(
        record: ProbationRecord,
        input: ProbationReviewInput,
    ): PolicyValidationResult {
        if (record.isConfirmed()) {
            return PolicyValidationResult(false, "Confirmed employees cannot undergo another probation review.")
        }
        if (record.parsedStatus() == ProbationStatus.NOT_APPLICABLE) {
            return PolicyValidationResult(false, "Probation is not applicable for this employee.")
        }
        if (!isValidIsoDate(input.reviewDateIso)) {
            return PolicyValidationResult(false, "Enter a valid review date (YYYY-MM-DD).")
        }
        if (input.remarks.trim().length < 5) {
            return PolicyValidationResult(false, "Enter review remarks (at least 5 characters).")
        }
        if (input.nextReviewDateIso.isNotBlank() && !isValidIsoDate(input.nextReviewDateIso)) {
            return PolicyValidationResult(false, "Enter a valid next review date (YYYY-MM-DD).")
        }
        return PolicyValidationResult(true)
    }

    fun validateProbationExtension(
        record: ProbationRecord,
        policy: ProbationPolicy,
        input: ProbationExtensionInput,
    ): PolicyValidationResult {
        if (record.isConfirmed()) {
            return PolicyValidationResult(false, "Cannot extend probation after confirmation.")
        }
        if (record.parsedStatus() == ProbationStatus.NOT_APPLICABLE) {
            return PolicyValidationResult(false, "Probation is not applicable for this employee.")
        }
        if (!isValidIsoDate(input.extensionStartDateIso)) {
            return PolicyValidationResult(false, "Enter a valid extension start date (YYYY-MM-DD).")
        }
        if (!isValidIsoDate(input.approvalDateIso)) {
            return PolicyValidationResult(false, "Enter a valid approval date (YYYY-MM-DD).")
        }
        if (input.extensionDurationMonths <= 0) {
            return PolicyValidationResult(false, "Extension duration must be at least 1 month.")
        }
        if (policy.maxExtensionCount <= 0 || record.extensionCount >= policy.maxExtensionCount) {
            return PolicyValidationResult(
                false,
                "Extension limit reached (${record.extensionCount}/${policy.maxExtensionCount} allowed by hospital policy).",
            )
        }
        if (policy.maxExtensionMonths <= 0 || input.extensionDurationMonths > policy.maxExtensionMonths) {
            return PolicyValidationResult(
                false,
                "Extension duration exceeds single-extension limit (${policy.maxExtensionMonths} months).",
            )
        }
        val projectedTotal = record.totalExtensionMonths + input.extensionDurationMonths
        if (projectedTotal > policy.maxExtensionMonths) {
            return PolicyValidationResult(
                false,
                "Cumulative extension ($projectedTotal months) exceeds hospital maximum (${policy.maxExtensionMonths} months).",
            )
        }
        if (input.reason.trim().length < 5) {
            return PolicyValidationResult(false, "Enter an extension reason (at least 5 characters).")
        }
        return PolicyValidationResult(true)
    }

    fun computeNewExpectedConfirmationAfterExtension(
        record: ProbationRecord,
        extensionStartDateIso: String,
        extensionMonths: Int,
    ): String? {
        // Prefer extending from the current expected confirmation date when start <= current expected,
        // otherwise extend from the explicit extension start date.
        val currentExp = parseIsoDate(record.currentExpectedConfirmationDateIso)
        val extStart = parseIsoDate(extensionStartDateIso) ?: return null
        val anchor = if (currentExp != null && extStart <= currentExp) currentExp else extStart
        return addMonths(anchor, extensionMonths).toIsoString()
    }

    fun validateConfirmation(
        record: ProbationRecord,
        policy: ProbationPolicy,
        input: ProbationConfirmationInput,
        hasCompletedReview: Boolean,
    ): PolicyValidationResult {
        if (record.isConfirmed()) {
            return PolicyValidationResult(false, "Employee is already confirmed. Duplicate confirmation is blocked.")
        }
        if (record.parsedStatus() == ProbationStatus.NOT_APPLICABLE) {
            return PolicyValidationResult(false, "Probation is not applicable for this employee.")
        }
        if (policy.reviewRequiredBeforeConfirmation && !hasCompletedReview) {
            return PolicyValidationResult(
                false,
                "Hospital policy requires at least one completed probation review before confirmation.",
            )
        }
        if (!isValidIsoDate(input.confirmationDateIso)) {
            return PolicyValidationResult(false, "Enter a valid confirmation date (YYYY-MM-DD).")
        }
        if (input.remarks.trim().length < 5) {
            return PolicyValidationResult(false, "Enter confirmation remarks (at least 5 characters).")
        }
        return PolicyValidationResult(true)
    }

    fun canManageJoiningProbation(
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
        permission = HrPermissionKey.EMPLOYEE_PROFILE_MGMT,
        hrAccountActive = hrAccountActive,
    )

    fun canConfigureProbationPolicy(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
    ): Boolean =
        callerRole == UserRole.HOSPITAL_ADMIN &&
            !callerHospitalId.isNullOrBlank() &&
            callerHospitalId == targetHospitalId

    fun computeDashboardStats(
        joiningRecords: List<JoiningRecord>,
        probationRecords: List<ProbationRecord>,
        todayIso: String,
    ): JoiningProbationDashboardStats {
        var onProbation = 0
        var dueCount = 0
        var extendedCount = 0
        var confirmedCount = 0
        probationRecords.forEach { rec ->
            when (rec.parsedStatus()) {
                ProbationStatus.CONFIRMED -> confirmedCount++
                ProbationStatus.EXTENDED -> {
                    extendedCount++
                    onProbation++
                    if (isConfirmationDue(rec, todayIso)) dueCount++
                }
                ProbationStatus.CONFIRMATION_DUE -> {
                    onProbation++
                    dueCount++
                }
                ProbationStatus.IN_PROGRESS -> {
                    onProbation++
                    if (isConfirmationDue(rec, todayIso)) dueCount++
                }
                ProbationStatus.NOT_STARTED, ProbationStatus.NOT_APPLICABLE -> Unit
            }
        }
        return JoiningProbationDashboardStats(
            totalNewJoinings = joiningRecords.size,
            joiningChecklistPending = joiningRecords.count { it.isChecklistPending() },
            employeesOnProbation = onProbation,
            confirmationDue = dueCount,
            probationExtended = extendedCount,
            confirmedEmployees = confirmedCount,
        )
    }

    fun filterJoiningRecords(
        joiningRecords: List<JoiningRecord>,
        probationMap: Map<String, ProbationRecord>,
        filter: JoiningReportFilter,
        todayIso: String,
    ): List<JoiningRecord> {
        val q = filter.searchQuery.trim().lowercase(Locale.ROOT)
        return joiningRecords.filter { jr ->
            val prob = probationMap[jr.employeeId]
            val matchesQuery = q.isEmpty() ||
                jr.employeeName.lowercase(Locale.ROOT).contains(q) ||
                jr.employeeCode.lowercase(Locale.ROOT).contains(q)
            val matchesDept = filter.departmentId.isNullOrBlank() || jr.departmentId == filter.departmentId
            val matchesDesig = filter.designationId.isNullOrBlank() || jr.designationId == filter.designationId
            val matchesType = filter.employmentType == null || jr.parsedEmploymentType() == filter.employmentType
            val matchesFrom = filter.fromDateIso.isBlank() || jr.joiningDateIso >= filter.fromDateIso.trim()
            val matchesTo = filter.toDateIso.isBlank() || jr.joiningDateIso <= filter.toDateIso.trim()
            val matchesProb = filter.probationStatus == null || run {
                val target = filter.probationStatus
                when {
                    prob == null -> target == ProbationStatus.NOT_STARTED || (!jr.probationApplicable && target == ProbationStatus.NOT_APPLICABLE)
                    target == ProbationStatus.CONFIRMATION_DUE -> isConfirmationDue(prob, todayIso) || prob.parsedStatus() == ProbationStatus.CONFIRMATION_DUE
                    else -> prob.parsedStatus() == target
                }
            }
            matchesQuery && matchesDept && matchesDesig && matchesType && matchesFrom && matchesTo && matchesProb
        }
    }

    fun buildMonthlySummaries(
        joiningRecords: List<JoiningRecord>,
        probationRecords: List<ProbationRecord>,
    ): List<MonthlyJoiningProbationSummary> {
        val months = sortedSetOf<String>(reverseOrder())
        val joiningByMonth = mutableMapOf<String, Int>()
        val pendingByMonth = mutableMapOf<String, Int>()
        val confirmedByMonth = mutableMapOf<String, Int>()
        val extendedByMonth = mutableMapOf<String, Int>()

        joiningRecords.forEach { jr ->
            val ym = parseIsoDate(jr.joiningDateIso)?.toYearMonth() ?: return@forEach
            months.add(ym)
            joiningByMonth[ym] = (joiningByMonth[ym] ?: 0) + 1
            if (jr.isChecklistPending()) {
                pendingByMonth[ym] = (pendingByMonth[ym] ?: 0) + 1
            }
        }
        probationRecords.forEach { pr ->
            pr.finalConfirmationDateIso?.let { iso ->
                parseIsoDate(iso)?.toYearMonth()?.let { ym ->
                    months.add(ym)
                    confirmedByMonth[ym] = (confirmedByMonth[ym] ?: 0) + 1
                }
            }
            if (pr.extensionCount > 0) {
                val ym = parseIsoDate(pr.currentExpectedConfirmationDateIso)?.toYearMonth()
                    ?: parseIsoDate(pr.probationStartDateIso)?.toYearMonth()
                if (ym != null) {
                    months.add(ym)
                    extendedByMonth[ym] = (extendedByMonth[ym] ?: 0) + 1
                }
            }
        }
        return months.map { ym ->
            MonthlyJoiningProbationSummary(
                yearMonth = ym,
                joiningsCount = joiningByMonth[ym] ?: 0,
                confirmedCount = confirmedByMonth[ym] ?: 0,
                extendedCount = extendedByMonth[ym] ?: 0,
                checklistPendingCount = pendingByMonth[ym] ?: 0,
            )
        }
    }

    /**
     * Suggested starter checklist templates shown ONLY when Hospital Admin explicitly initializes
     * a hospital's checklist configuration — never auto-marked complete and fully editable/deactivatable.
     */
    fun suggestedChecklistTemplates(hospitalId: String): List<JoiningChecklistTemplate> = listOf(
        JoiningChecklistTemplate(id = "tmpl_appointment_letter", hospitalId = hospitalId, title = "Appointment Letter", description = "Signed appointment letter record", required = true, linkedDocumentCategory = "APPOINTMENT_LETTER", sortOrder = 1),
        JoiningChecklistTemplate(id = "tmpl_joining_letter", hospitalId = hospitalId, title = "Joining Letter", description = "Employee joining letter record", required = true, linkedDocumentCategory = "JOINING_LETTER", sortOrder = 2),
        JoiningChecklistTemplate(id = "tmpl_identity_docs", hospitalId = hospitalId, title = "Identity Documents", description = "Masked Aadhaar / PAN / Passport metadata", required = true, linkedDocumentCategory = "AADHAAR_CARD", sortOrder = 3),
        JoiningChecklistTemplate(id = "tmpl_address_proof", hospitalId = hospitalId, title = "Address Proof", description = "Current residential address proof", required = true, linkedDocumentCategory = "ADDRESS_PROOF", sortOrder = 4),
        JoiningChecklistTemplate(id = "tmpl_education_certs", hospitalId = hospitalId, title = "Education Certificates", description = "Degree / nursing / medical qualification certificates", required = true, linkedDocumentCategory = "EDUCATION_CERTIFICATES", sortOrder = 5),
        JoiningChecklistTemplate(id = "tmpl_experience_docs", hospitalId = hospitalId, title = "Previous Experience Documents", description = "Relieving or experience letters (if applicable)", required = false, linkedDocumentCategory = "EXPERIENCE_CERTIFICATES", sortOrder = 6),
        JoiningChecklistTemplate(id = "tmpl_bank_details", hospitalId = hospitalId, title = "Bank Details", description = "Salary bank proof document", required = true, linkedDocumentCategory = "BANK_DETAILS_DOCUMENT", sortOrder = 7),
        JoiningChecklistTemplate(id = "tmpl_emergency_contact", hospitalId = hospitalId, title = "Emergency Contact Details", description = "Verified next-of-kin contact details", required = true, linkedDocumentCategory = null, sortOrder = 8),
        JoiningChecklistTemplate(id = "tmpl_profile_completion", hospitalId = hospitalId, title = "Employee Profile Completion", description = "Complete department, designation & profile fields", required = true, linkedDocumentCategory = null, sortOrder = 9),
    )
}
