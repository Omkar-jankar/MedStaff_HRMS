package com.example.domain.usecase

import com.example.models.AttendanceCorrectionRequest
import com.example.models.Employee
import com.example.models.EmployeeLeaveBalance
import com.example.models.EssConstants
import com.example.models.EssDashboardConfig
import com.example.models.EssDashboardSnapshot
import com.example.models.EssEditableField
import com.example.models.EssModuleKey
import com.example.models.EssNotificationItem
import com.example.models.EssProfileUpdateFormInput
import com.example.models.EssSearchItem
import com.example.models.EssSummaryCardData
import com.example.models.EssSummaryCardKey
import com.example.models.GpsAttendanceRecord
import com.example.models.HandoverTask
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.LoanAccount
import com.example.models.PayrollWorkflowStatus
import com.example.models.ProfileUpdateRequest
import com.example.models.SalarySlipRecord
import com.example.models.ShiftAssignment
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure JVM helper for Phase 25 Employee Self-Service Dashboard.
 * Never fabricates dashboard values: unavailable data always resolves to [EssConstants.NOT_AVAILABLE].
 * Reuses existing Phase 8–24 records without duplicating payroll, leave, or overtime calculation engines.
 */
object EssHelper {

    private val FINALIZED_SLIP_PAYMENT_STATUSES = setOf(
        PayrollWorkflowStatus.FINALIZED.name,
        PayrollWorkflowStatus.PAYMENT_PENDING.name,
        PayrollWorkflowStatus.PARTIALLY_PAID.name,
        PayrollWorkflowStatus.PAID.name,
    )

    private val PENDING_LEAVE_STATUSES = setOf(
        "PENDING",
        "SUBMITTED",
        "PENDING_HR_VERIFICATION",
        "PENDING_ADMIN_APPROVAL",
    )

    private val PENDING_CORRECTION_STATUSES = setOf(
        "PENDING_HR_VERIFICATION",
        "PENDING_ADMIN_APPROVAL",
        "APPLYING",
    )

    private val MOBILE_REGEX = Regex("^(\\+91)?[6-9][0-9]{9}$")
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun greetingKeyForHour(hour24: Int): String = when (hour24) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..20 -> "evening"
        else -> "night"
    }

    fun todayIso(zoneId: ZoneId = ZoneId.systemDefault()): String =
        LocalDate.now(zoneId).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun currentHour(zoneId: ZoneId = ZoneId.systemDefault()): Int =
        LocalTime.now(zoneId).hour

    fun isModuleEnabled(config: EssDashboardConfig?, module: EssModuleKey): Boolean {
        if (config == null) return true
        return module.key !in config.disabledModules
    }

    fun orderedVisibleCards(config: EssDashboardConfig?): List<EssSummaryCardKey> {
        val visible = config?.visibleCards?.toSet() ?: EssSummaryCardKey.allKeys().toSet()
        val ordered = config?.cardOrder?.mapNotNull { EssSummaryCardKey.fromKey(it) } ?: emptyList()
        val remaining = EssSummaryCardKey.entries.filter { it !in ordered }
        return (ordered + remaining).filter { it.key in visible }
    }

    fun isCacheStale(
        lastSyncedEpochMs: Long,
        nowEpochMs: Long,
        thresholdMs: Long = EssConstants.CACHE_STALE_THRESHOLD_MS,
    ): Boolean {
        if (lastSyncedEpochMs <= 0L) return true
        return (nowEpochMs - lastSyncedEpochMs) > thresholdMs
    }

    /**
     * Phase 22 privacy guard: Draft payroll is NEVER exposed as a finalized salary slip.
     */
    fun isVisibleEmployeeSalarySlip(slip: SalarySlipRecord): Boolean {
        if (!slip.isLatestVersion) return false
        val st = slip.paymentStatus.uppercase(Locale.ROOT)
        if (st == "DRAFT" || st == "CALCULATED" || st == "PENDING_VERIFICATION" || st == "HR_VERIFIED") {
            return false
        }
        return st in FINALIZED_SLIP_PAYMENT_STATUSES
    }

    fun normalizeMobileOrNull(raw: String): String? {
        val cleaned = raw.trim().replace(" ", "").replace("-", "")
        if (cleaned.isEmpty()) return null
        if (!MOBILE_REGEX.matches(cleaned)) return null
        return if (cleaned.startsWith("+91")) cleaned else "+91$cleaned"
    }

    fun normalizeEmailOrNull(raw: String): String? {
        val cleaned = raw.trim().lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return null
        return cleaned.takeIf { EMAIL_REGEX.matches(it) }
    }

    data class ProfileValidationResult(
        val valid: Boolean,
        val errorMessage: String? = null,
        val sanitizedChanges: Map<String, String> = emptyMap(),
        val previousValues: Map<String, String> = emptyMap(),
        val normalizedMobile: String? = null,
        val normalizedEmail: String? = null,
    )

    fun validateProfileUpdateInput(
        employee: Employee,
        config: EssDashboardConfig?,
        input: EssProfileUpdateFormInput,
        existingRequests: List<ProfileUpdateRequest>,
        duplicateMobileFound: Boolean = false,
        duplicateEmailFound: Boolean = false,
    ): ProfileValidationResult {
        if (existingRequests.any { it.status == "PENDING" }) {
            return ProfileValidationResult(
                valid = false,
                errorMessage = "You already have a pending profile update request.",
            )
        }
        val editable = (config?.editableProfileFields?.ifEmpty { EssConstants.DEFAULT_EDITABLE_FIELDS }
            ?: EssConstants.DEFAULT_EDITABLE_FIELDS).toSet()

        val changes = linkedMapOf<String, String>()
        val previous = linkedMapOf<String, String>()
        var normMobile: String? = null
        var normEmail: String? = null

        val mobileInput = input.mobile.trim()
        if (mobileInput.isNotEmpty() && mobileInput != employee.phone.orEmpty().trim()) {
            if (EssEditableField.MOBILE.name !in editable) {
                return ProfileValidationResult(false, "Mobile number edits are disabled by Hospital Admin.")
            }
            val norm = normalizeMobileOrNull(mobileInput)
                ?: return ProfileValidationResult(false, "Enter a valid 10-digit Indian mobile number.")
            if (duplicateMobileFound && norm != employee.mobileNormalized) {
                return ProfileValidationResult(false, "This mobile number is already registered to another account.")
            }
            normMobile = norm
            changes[EssEditableField.MOBILE.name] = mobileInput
            previous[EssEditableField.MOBILE.name] = employee.phone.orEmpty()
        }

        val emailInput = input.email.trim()
        if (emailInput.isNotEmpty() && !emailInput.equals(employee.email.orEmpty().trim(), ignoreCase = true)) {
            if (EssEditableField.EMAIL.name !in editable) {
                return ProfileValidationResult(false, "Email edits are disabled by Hospital Admin.")
            }
            val norm = normalizeEmailOrNull(emailInput)
                ?: return ProfileValidationResult(false, "Enter a valid email address.")
            if (duplicateEmailFound && norm != employee.emailLower) {
                return ProfileValidationResult(false, "This email address is already registered to another account.")
            }
            normEmail = norm
            changes[EssEditableField.EMAIL.name] = norm
            previous[EssEditableField.EMAIL.name] = employee.email.orEmpty()
        }

        val addressInput = input.address.trim()
        if (addressInput.isNotEmpty() && addressInput != employee.address.orEmpty().trim()) {
            if (EssEditableField.ADDRESS.name !in editable) {
                return ProfileValidationResult(false, "Address edits are disabled by Hospital Admin.")
            }
            if (addressInput.length < 5 || addressInput.length > 300) {
                return ProfileValidationResult(false, "Address must be between 5 and 300 characters.")
            }
            changes[EssEditableField.ADDRESS.name] = addressInput
            previous[EssEditableField.ADDRESS.name] = employee.address.orEmpty()
        }

        val emergencyInput = input.emergencyContact.trim()
        if (emergencyInput.isNotEmpty()) {
            if (EssEditableField.EMERGENCY_CONTACT.name !in editable) {
                return ProfileValidationResult(false, "Emergency contact edits are disabled by Hospital Admin.")
            }
            if (emergencyInput.length < 5 || emergencyInput.length > 120) {
                return ProfileValidationResult(false, "Emergency contact must be between 5 and 120 characters.")
            }
            changes[EssEditableField.EMERGENCY_CONTACT.name] = emergencyInput
            previous[EssEditableField.EMERGENCY_CONTACT.name] = ""
        }

        val photoMetaInput = input.profilePhotoMeta.trim()
        if (photoMetaInput.isNotEmpty()) {
            if (EssEditableField.PROFILE_PHOTO_META.name !in editable) {
                return ProfileValidationResult(false, "Profile photo metadata edits are disabled by Hospital Admin.")
            }
            if (photoMetaInput.length > 200) {
                return ProfileValidationResult(false, "Photo metadata label is too long.")
            }
            changes[EssEditableField.PROFILE_PHOTO_META.name] = photoMetaInput
            previous[EssEditableField.PROFILE_PHOTO_META.name] = employee.profilePhotoUploadStatus ?: EssConstants.PENDING_STORAGE
        }

        if (changes.isEmpty()) {
            return ProfileValidationResult(false, "No permitted changes entered.")
        }
        val reason = input.reason.trim()
        if (reason.length < 3 || reason.length > 300) {
            return ProfileValidationResult(false, "Please provide a brief reason (3–300 characters).")
        }
        return ProfileValidationResult(
            valid = true,
            sanitizedChanges = changes,
            previousValues = previous,
            normalizedMobile = normMobile,
            normalizedEmail = normEmail,
        )
    }

    fun buildDashboardSnapshot(
        hospitalId: String,
        userId: String,
        employee: Employee?,
        departmentName: String,
        designationName: String,
        todayIso: String,
        hour24: Int,
        attendanceRecords: List<GpsAttendanceRecord>,
        correctionRequests: List<AttendanceCorrectionRequest>,
        leaveBalance: EmployeeLeaveBalance?,
        leaveApplications: List<LeaveApplication>,
        shiftAssignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        salarySlips: List<SalarySlipRecord>,
        loanAccounts: List<LoanAccount>,
        handoverTasks: List<HandoverTask>,
        notifications: List<EssNotificationItem>,
        lastSyncedEpochMs: Long,
    ): EssDashboardSnapshot {
        val currentMonthPrefix = todayIso.take(7)

        val todayAtt = attendanceRecords.firstOrNull { it.effectiveDateIso() == todayIso }
        val todayAttText: String
        val todayAttSub: String
        if (todayAtt != null) {
            todayAttText = todayAtt.attendanceStatus.ifBlank { todayAtt.status }.replace('_', ' ')
            todayAttSub = buildString {
                if (todayAtt.checkInTime != null) append("In: ${formatEpochTime(todayAtt.checkInTime.toDate().time)}")
                if (todayAtt.checkOutTime != null) {
                    if (isNotEmpty()) append(" • ")
                    append("Out: ${formatEpochTime(todayAtt.checkOutTime.toDate().time)}")
                }
                if (todayAtt.validationStatus == EssConstants.PENDING_BACKEND_VALIDATION) {
                    if (isNotEmpty()) append(" • ")
                    append("Pending Validation")
                }
            }
        } else {
            todayAttText = EssConstants.NOT_AVAILABLE
            todayAttSub = "No punch recorded today"
        }

        val monthAtt = attendanceRecords.filter { it.effectiveDateIso().startsWith(currentMonthPrefix) }
        val monthAttText: String
        val monthAttSub: String
        if (monthAtt.isNotEmpty()) {
            val presentCount = monthAtt.count {
                val s = it.attendanceStatus.ifBlank { it.status }.uppercase(Locale.ROOT)
                s == "PRESENT" || s == "LATE" || s == "HALF_DAY" || s == "OUTDOOR_DUTY"
            }
            monthAttText = "$presentCount / ${monthAtt.size}"
            val mins = monthAtt.sumOf { it.workingMinutes }
            monthAttSub = "${mins / 60}h ${mins % 60}m logged"
        } else {
            monthAttText = EssConstants.NOT_AVAILABLE
            monthAttSub = currentMonthPrefix
        }

        val leaveBalText: String
        val leaveBalSub: String
        if (leaveBalance != null && leaveBalance.buckets.isNotEmpty()) {
            val paid = leaveBalance.totalAvailablePaid()
            leaveBalText = "${formatDays(paid)} d"
            leaveBalSub = "${leaveBalance.buckets.size} leave type(s)"
        } else {
            leaveBalText = EssConstants.NOT_AVAILABLE
            leaveBalSub = "No balance assigned"
        }

        val todayShift = shiftAssignments.firstOrNull {
            it.isActive() && it.startDateIso <= todayIso && it.endDateIso >= todayIso
        }
        val shiftText: String
        val shiftSub: String
        if (todayShift != null) {
            shiftText = todayShift.shiftName.ifBlank { todayShift.shiftCode }
            shiftSub = "${todayShift.startTimeLocal}–${todayShift.endTimeLocal}"
        } else {
            shiftText = EssConstants.NOT_AVAILABLE
            shiftSub = "No active shift assigned"
        }

        val pendingLeaves = leaveApplications.count { it.requestStatus in PENDING_LEAVE_STATUSES }
        val pendingLeaveText = if (leaveApplications.isEmpty()) EssConstants.NOT_AVAILABLE else pendingLeaves.toString()
        val pendingLeaveSub = when {
            leaveApplications.isEmpty() -> "No leave requests"
            pendingLeaves == 0 -> "All requests processed"
            else -> "Awaiting approval"
        }

        val upcomingHolidays = holidays
            .filter { it.isActive() && it.dateIso >= todayIso }
            .sortedBy { it.dateIso }
        val nextHolidayText = if (upcomingHolidays.isEmpty()) EssConstants.NOT_AVAILABLE else "${upcomingHolidays.size}"
        val nextHolidaySub = upcomingHolidays.firstOrNull()?.let { "${it.name} (${it.dateIso})" } ?: "None upcoming"

        val finalizedSlips = salarySlips
            .filter { isVisibleEmployeeSalarySlip(it) }
            .sortedByDescending { it.periodCode }
        val latestSlip = finalizedSlips.firstOrNull()
        val slipText = if (latestSlip != null) "₹${formatMoney(latestSlip.netSalary)}" else EssConstants.NOT_AVAILABLE
        val slipSub = if (latestSlip != null) "${latestSlip.periodCode} • ${latestSlip.paymentStatus.replace('_', ' ')}" else "No finalized slip"

        val openLoans = loanAccounts.filter { it.closureStatus == "OPEN" }
        val loanText: String
        val loanSub: String
        if (loanAccounts.isEmpty()) {
            loanText = EssConstants.NOT_AVAILABLE
            loanSub = "No loan accounts"
        } else {
            val totalOut = openLoans.fold(BigDecimal.ZERO) { acc, acct ->
                acc + (acct.totalOutstanding.toBigDecimalOrNull() ?: BigDecimal.ZERO)
            }.setScale(2, RoundingMode.HALF_UP)
            loanText = "₹${totalOut.toPlainString()}"
            loanSub = "${openLoans.size} active loan(s)"
        }

        val pendingCorrections = correctionRequests.count { it.requestStatus in PENDING_CORRECTION_STATUSES }
        val pendingHandovers = handoverTasks.count { it.status == "ASSIGNED" || it.status == "IN_PROGRESS" }
        val pendingTasksCount = pendingHandovers + pendingCorrections
        val pendingTasksText = pendingTasksCount.toString()
        val pendingTasksSub = "$pendingHandovers handover • $pendingCorrections correction"

        val unreadCount = notifications.count { !it.read }
        val notifText = if (notifications.isEmpty()) EssConstants.NOT_AVAILABLE else "$unreadCount unread"
        val notifSub = if (notifications.isEmpty()) "No alerts yet" else "${notifications.size} total"

        return EssDashboardSnapshot(
            hospitalId = hospitalId,
            userId = userId,
            employeeId = employee?.id.orEmpty(),
            employeeCode = employee?.employeeCode.orEmpty(),
            fullName = employee?.fullName.orEmpty(),
            departmentName = departmentName.ifBlank { employee?.departmentId.orEmpty() },
            designationName = designationName.ifBlank { employee?.designationId.orEmpty() },
            employmentStatus = employee?.employmentStatus.orEmpty(),
            photoStatus = employee?.profilePhotoUploadStatus ?: EssConstants.PENDING_STORAGE,
            todayDateIso = todayIso,
            greetingKey = greetingKeyForHour(hour24),
            todayAttendanceText = todayAttText,
            todayAttendanceSub = todayAttSub,
            monthlyAttendanceText = monthAttText,
            monthlyAttendanceSub = monthAttSub,
            leaveBalanceText = leaveBalText,
            leaveBalanceSub = leaveBalSub,
            currentShiftText = shiftText,
            currentShiftSub = shiftSub,
            pendingLeaveText = pendingLeaveText,
            pendingLeaveSub = pendingLeaveSub,
            upcomingHolidaysText = nextHolidayText,
            upcomingHolidaysSub = nextHolidaySub,
            latestSalarySlipText = slipText,
            latestSalarySlipSub = slipSub,
            loanOutstandingText = loanText,
            loanOutstandingSub = loanSub,
            pendingTasksText = pendingTasksText,
            pendingTasksSub = pendingTasksSub,
            notificationsText = notifText,
            notificationsSub = notifSub,
            pendingTasksCount = pendingTasksCount,
            unreadNotificationsCount = unreadCount,
            lastSyncedEpochMs = lastSyncedEpochMs,
            isFromCache = false,
        )
    }

    fun buildSummaryCards(
        snapshot: EssDashboardSnapshot,
        config: EssDashboardConfig?,
    ): List<EssSummaryCardData> {
        val ordered = orderedVisibleCards(config)
        return ordered.map { key ->
            val (value, sub, target) = when (key) {
                EssSummaryCardKey.TODAY_ATTENDANCE -> Triple(snapshot.todayAttendanceText, snapshot.todayAttendanceSub, EssModuleKey.ATTENDANCE)
                EssSummaryCardKey.MONTHLY_ATTENDANCE -> Triple(snapshot.monthlyAttendanceText, snapshot.monthlyAttendanceSub, EssModuleKey.ATTENDANCE)
                EssSummaryCardKey.LEAVE_BALANCE -> Triple(snapshot.leaveBalanceText, snapshot.leaveBalanceSub, EssModuleKey.LEAVE)
                EssSummaryCardKey.CURRENT_SHIFT -> Triple(snapshot.currentShiftText, snapshot.currentShiftSub, EssModuleKey.MY_SHIFT)
                EssSummaryCardKey.PENDING_LEAVE -> Triple(snapshot.pendingLeaveText, snapshot.pendingLeaveSub, EssModuleKey.LEAVE)
                EssSummaryCardKey.UPCOMING_HOLIDAYS -> Triple(snapshot.upcomingHolidaysText, snapshot.upcomingHolidaysSub, EssModuleKey.MY_SHIFT)
                EssSummaryCardKey.LATEST_SALARY_SLIP -> Triple(snapshot.latestSalarySlipText, snapshot.latestSalarySlipSub, EssModuleKey.SALARY_SLIPS)
                EssSummaryCardKey.LOAN_OUTSTANDING -> Triple(snapshot.loanOutstandingText, snapshot.loanOutstandingSub, EssModuleKey.LOAN_ADVANCE)
                EssSummaryCardKey.PENDING_TASKS -> Triple(snapshot.pendingTasksText, snapshot.pendingTasksSub, EssModuleKey.RESIGNATION_EXIT)
                EssSummaryCardKey.NOTIFICATIONS -> Triple(snapshot.notificationsText, snapshot.notificationsSub, EssModuleKey.NOTIFICATIONS)
            }
            EssSummaryCardData(
                key = key,
                title = key.defaultLabel,
                value = value,
                subtitle = sub,
                isUnavailable = value == EssConstants.NOT_AVAILABLE,
                targetModule = target,
            )
        }.filter { isModuleEnabled(config, it.targetModule) }
    }

    fun buildSearchItems(
        config: EssDashboardConfig?,
        notifications: List<EssNotificationItem>,
        slips: List<SalarySlipRecord>,
        holidays: List<HolidayRecord>,
    ): List<EssSearchItem> {
        val base = EssModuleKey.entries
            .filter { isModuleEnabled(config, it) }
            .map { EssSearchItem("mod_${it.key}", it.defaultLabel, "Open module", it, it.key.lowercase(Locale.ROOT)) }

        val dynamic = buildList {
            if (isModuleEnabled(config, EssModuleKey.NOTIFICATIONS)) {
                notifications.take(20).forEach { n ->
                    add(EssSearchItem("ntf_${n.id}", n.title, n.categoryLabel, EssModuleKey.NOTIFICATIONS, n.body))
                }
            }
            if (isModuleEnabled(config, EssModuleKey.SALARY_SLIPS)) {
                slips.filter { isVisibleEmployeeSalarySlip(it) }.take(12).forEach { s ->
                    add(EssSearchItem("slip_${s.id}", "Salary Slip ${s.periodCode}", s.slipNumber, EssModuleKey.SALARY_SLIPS, s.paymentStatus))
                }
            }
            if (isModuleEnabled(config, EssModuleKey.MY_SHIFT)) {
                holidays.filter { it.isActive() }.take(12).forEach { h ->
                    add(EssSearchItem("hol_${h.id}", h.name, h.dateIso, EssModuleKey.MY_SHIFT, h.holidayType))
                }
            }
        }
        return base + dynamic
    }

    fun filterSearchItems(query: String, config: EssDashboardConfig?, items: List<EssSearchItem>): List<EssSearchItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        return items.filter { item ->
            isModuleEnabled(config, item.module) && (
                item.title.lowercase(Locale.ROOT).contains(q) ||
                    item.subtitle.lowercase(Locale.ROOT).contains(q) ||
                    item.keywords.lowercase(Locale.ROOT).contains(q)
                )
        }.take(20)
    }

    private fun formatDays(d: Double): String =
        if (d % 1.0 == 0.0) d.toInt().toString() else String.format(Locale.US, "%.1f", d)

    private fun formatMoney(raw: String): String =
        (raw.toBigDecimalOrNull() ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun formatEpochTime(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalTime()
            .format(DateTimeFormatter.ofPattern("HH:mm"))
}
