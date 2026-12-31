package com.example.domain.usecase

import com.example.models.AdminActivityItem
import com.example.models.AdminDashboardCallerAccess
import com.example.models.AdminDashboardConstants
import com.example.models.AdminDashboardSnapshot
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceRecordStatus
import com.example.models.AttendanceSummaryStats
import com.example.models.AuditLog
import com.example.models.DailyAttendancePoint
import com.example.models.Department
import com.example.models.DepartmentSummaryItem
import com.example.models.Employee
import com.example.models.EmployeeSummaryStats
import com.example.models.EmploymentStatus
import com.example.models.GpsAttendanceRecord
import com.example.models.HrAccount
import com.example.models.HrAccountStatus
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.LoanApplication
import com.example.models.LoanApplicationStatus
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.PendingApprovalsSummary
import com.example.models.ProfileUpdateRequest
import com.example.models.ResignationApplication
import com.example.models.ResignationStatus
import com.example.models.SupportRequest
import com.example.models.UpcomingBirthdayItem
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure JVM analytics calculator for Phase 26 Hospital Admin / HR Dashboard.
 * Aggregates existing Phase 8–25 records strictly honoring [AdminDashboardCallerAccess].
 */
object AdminDashboardCalculator {

    private val pendingLoanStatuses = setOf(
        LoanApplicationStatus.SUBMITTED,
        LoanApplicationStatus.PENDING_HR_VERIFICATION,
        LoanApplicationStatus.PENDING_ADMIN_APPROVAL,
    )

    private val pendingResignationStatuses = setOf(
        ResignationStatus.SUBMITTED,
        ResignationStatus.PENDING_HR_REVIEW,
        ResignationStatus.PENDING_ADMIN_APPROVAL,
        ResignationStatus.WITHDRAWAL_REQUESTED,
    )

    private val openSupportStatuses = setOf("OPEN", "IN_PROGRESS", "PENDING")

    fun buildSnapshot(
        access: AdminDashboardCallerAccess,
        todayIso: String,
        employees: List<Employee> = emptyList(),
        departments: List<Department> = emptyList(),
        hrAccounts: List<HrAccount> = emptyList(),
        attendanceRecords: List<GpsAttendanceRecord> = emptyList(),
        leaveApplications: List<LeaveApplication> = emptyList(),
        correctionRequests: List<AttendanceCorrectionRequest> = emptyList(),
        overtimeApplications: List<OvertimeApplication> = emptyList(),
        outdoorDutyRequests: List<OutdoorDutyRequest> = emptyList(),
        profileUpdateRequests: List<ProfileUpdateRequest> = emptyList(),
        loanApplications: List<LoanApplication> = emptyList(),
        resignationApplications: List<ResignationApplication> = emptyList(),
        auditLogs: List<AuditLog> = emptyList(),
        supportRequests: List<SupportRequest> = emptyList(),
        lastSyncedEpochMs: Long = 0L,
        dataTruncated: Boolean = false,
        employeesAvailable: Boolean = access.canViewEmployees,
        attendanceAvailable: Boolean = access.canViewAttendance,
        hrAccountsAvailable: Boolean = access.canManageHr,
        leaveAvailable: Boolean = access.canViewLeave,
        correctionsAvailable: Boolean = access.canViewCorrections,
        overtimeAvailable: Boolean = access.canViewOvertime,
        outdoorDutyAvailable: Boolean = access.canViewOutdoorDuty,
        profileRequestsAvailable: Boolean = access.canViewProfileRequests,
        loansAvailable: Boolean = access.canViewLoans,
        exitAvailable: Boolean = access.canViewExit,
        activitiesAvailable: Boolean = access.canViewRecentActivities,
        supportAvailable: Boolean = access.canViewNotificationsHub,
    ): AdminDashboardSnapshot {
        val today = runCatching { LocalDate.parse(todayIso) }.getOrElse { LocalDate.now() }
        val normalizedTodayIso = today.toString()

        val employeeStats = if (access.canViewEmployees && employeesAvailable) {
            computeEmployeeStats(
                employees = employees,
                hrAccounts = if (access.canManageHr && hrAccountsAvailable) hrAccounts else emptyList(),
                includeHr = access.canManageHr && hrAccountsAvailable,
            )
        } else {
            EmployeeSummaryStats(available = false)
        }

        val approvedLeaves = if (leaveAvailable) {
            leaveApplications.filter { it.parsedStatus() == LeaveRequestStatus.APPROVED }
        } else {
            emptyList()
        }

        val todayAttendance = if (access.canViewAttendance && attendanceAvailable) {
            computeAttendanceForDate(
                date = today,
                records = attendanceRecords,
                approvedLeaves = approvedLeaves,
                activeEmployeeDenominator = if (employeeStats.available) employeeStats.activeEmployees else 0,
            )
        } else {
            AttendanceSummaryStats(available = false)
        }

        val weeklyAttendance = if (access.canViewAttendance && attendanceAvailable) {
            (6L downTo 0L).map { offset ->
                val day = today.minusDays(offset)
                val dayStats = computeAttendanceForDate(
                    date = day,
                    records = attendanceRecords,
                    approvedLeaves = approvedLeaves,
                    activeEmployeeDenominator = 0,
                )
                DailyAttendancePoint(
                    dateIso = day.toString(),
                    shortLabel = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    present = dayStats.present,
                    late = dayStats.late + dayStats.halfDay,
                    absent = dayStats.absent,
                    onLeave = dayStats.onLeave,
                )
            }
        } else {
            emptyList()
        }

        val monthlyAttendance = if (access.canViewAttendance && attendanceAvailable) {
            computeMonthlyAttendance(
                month = YearMonth.from(today),
                upToDate = today,
                records = attendanceRecords,
                approvedLeaves = approvedLeaves,
            )
        } else {
            AttendanceSummaryStats(available = false)
        }

        val departmentSummaries = if (access.canViewEmployees && employeesAvailable) {
            computeDepartmentSummaries(employees = employees, departments = departments)
        } else {
            emptyList()
        }

        val upcomingBirthdays = if (access.canViewBirthdays && employeesAvailable) {
            computeUpcomingBirthdays(
                today = today,
                employees = employees,
                departments = departments,
                lookaheadDays = AdminDashboardConstants.BIRTHDAY_LOOKAHEAD_DAYS,
                limit = AdminDashboardConstants.MAX_UPCOMING_BIRTHDAYS,
            )
        } else {
            emptyList()
        }

        val pendingApprovals = PendingApprovalsSummary(
            leave = if (access.canViewLeave && leaveAvailable) {
                leaveApplications.count { it.parsedStatus().isPendingReview() }
            } else null,
            attendanceCorrections = if (access.canViewCorrections && correctionsAvailable) {
                correctionRequests.count { it.parsedStatus().isPendingReview() }
            } else null,
            overtime = if (access.canViewOvertime && overtimeAvailable) {
                overtimeApplications.count { it.parsedStatus().isPendingReview() }
            } else null,
            outdoorDuty = if (access.canViewOutdoorDuty && outdoorDutyAvailable) {
                outdoorDutyRequests.count { it.isPending() }
            } else null,
            profileUpdates = if (access.canViewProfileRequests && profileRequestsAvailable) {
                profileUpdateRequests.count { it.status.equals("PENDING", ignoreCase = true) }
            } else null,
            loans = if (access.canViewLoans && loansAvailable) {
                loanApplications.count { it.parsedStatus() in pendingLoanStatuses }
            } else null,
            resignations = if (access.canViewExit && exitAvailable) {
                resignationApplications.count { it.parsedStatus() in pendingResignationStatuses }
            } else null,
        )

        val recentActivities = if (access.canViewRecentActivities && activitiesAvailable) {
            auditLogs
                .map { log ->
                    AdminActivityItem(
                        id = log.id,
                        action = log.action,
                        summary = log.summary.ifBlank { log.action },
                        entityType = log.entityType,
                        timestampEpochMs = log.createdAt?.toDate()?.time ?: 0L,
                    )
                }
                .sortedByDescending { it.timestampEpochMs }
                .take(AdminDashboardConstants.MAX_RECENT_ACTIVITIES)
        } else {
            emptyList()
        }

        val openSupportCount = if (access.canViewNotificationsHub && supportAvailable) {
            supportRequests.count { it.status.uppercase(Locale.US) in openSupportStatuses }
        } else {
            null
        }

        return AdminDashboardSnapshot(
            hospitalId = access.hospitalId,
            userId = access.uid,
            asOfDateIso = normalizedTodayIso,
            employees = employeeStats,
            todayAttendance = todayAttendance,
            weeklyAttendance = weeklyAttendance,
            monthlyAttendance = monthlyAttendance,
            pendingApprovals = pendingApprovals,
            departmentSummaries = departmentSummaries,
            upcomingBirthdays = upcomingBirthdays,
            recentActivities = recentActivities,
            openSupportCount = openSupportCount,
            unreadNotificationsCount = null,
            lastSyncedEpochMs = lastSyncedEpochMs,
            dataTruncated = dataTruncated,
        )
    }

    internal fun computeEmployeeStats(
        employees: List<Employee>,
        hrAccounts: List<HrAccount>,
        includeHr: Boolean,
    ): EmployeeSummaryStats {
        val active = employees.count { it.isRecordActive() }
        val onLeave = employees.count { it.parsedStatus() == EmploymentStatus.ON_LEAVE }
        val inactive = (employees.size - active).coerceAtLeast(0)

        var hrTotal = 0
        var hrActive = 0
        var hrInactive = 0
        var hrPending = 0
        if (includeHr) {
            hrTotal = hrAccounts.size
            for (hr in hrAccounts) {
                val status = hr.parsedStatus()
                when {
                    status == HrAccountStatus.PENDING_BACKEND -> hrPending++
                    hr.active && status == HrAccountStatus.ACTIVE -> hrActive++
                    else -> hrInactive++
                }
            }
        }

        return EmployeeSummaryStats(
            totalEmployees = employees.size,
            activeEmployees = active,
            inactiveEmployees = inactive,
            onLeaveStatusEmployees = onLeave,
            totalHrAccounts = hrTotal,
            activeHrAccounts = hrActive,
            inactiveHrAccounts = hrInactive,
            pendingBackendHrAccounts = hrPending,
            available = true,
        )
    }

    internal fun computeAttendanceForDate(
        date: LocalDate,
        records: List<GpsAttendanceRecord>,
        approvedLeaves: List<LeaveApplication>,
        activeEmployeeDenominator: Int,
    ): AttendanceSummaryStats {
        val targetIso = date.toString()
        val dedupedByEmployee = deduplicateRecordsForDate(records, targetIso)

        var present = 0
        var late = 0
        var halfDay = 0
        var absent = 0
        var pendingValidation = 0
        var incomplete = 0
        val checkedInEmployees = mutableSetOf<String>()

        for ((empKey, rec) in dedupedByEmployee) {
            when (rec.parsedAttendanceStatus()) {
                AttendanceRecordStatus.PRESENT -> {
                    present++
                    checkedInEmployees.add(empKey)
                }
                AttendanceRecordStatus.LATE -> {
                    late++
                    checkedInEmployees.add(empKey)
                }
                AttendanceRecordStatus.HALF_DAY -> {
                    halfDay++
                    checkedInEmployees.add(empKey)
                }
                AttendanceRecordStatus.ABSENT -> absent++
                AttendanceRecordStatus.PENDING_VALIDATION -> {
                    pendingValidation++
                    if (rec.hasCheckIn()) checkedInEmployees.add(empKey)
                }
                AttendanceRecordStatus.INCOMPLETE -> {
                    incomplete++
                    if (rec.hasCheckIn()) checkedInEmployees.add(empKey)
                }
                AttendanceRecordStatus.REJECTED -> absent++
            }
        }

        val onLeaveEmployees = approvedLeaves
            .filter { leave -> isDateWithinRange(date, leave.fromDate, leave.toDate) }
            .mapNotNull { it.employeeId.takeIf(String::isNotBlank) }
            .toSet()
            .filterNot { it in checkedInEmployees }
            .size

        val totalAttended = present + late + halfDay
        val recordedBase = totalAttended + absent
        val denominator = when {
            activeEmployeeDenominator > 0 -> maxOf(recordedBase, (activeEmployeeDenominator - onLeaveEmployees).coerceAtLeast(0))
            else -> recordedBase
        }
        val ratePercent = if (denominator > 0) {
            ((totalAttended * 100.0) / denominator).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        return AttendanceSummaryStats(
            totalRecords = dedupedByEmployee.size,
            present = present,
            late = late,
            halfDay = halfDay,
            absent = absent,
            onLeave = onLeaveEmployees,
            pendingValidation = pendingValidation,
            incomplete = incomplete,
            attendanceRatePercent = ratePercent,
            available = true,
        )
    }

    internal fun computeMonthlyAttendance(
        month: YearMonth,
        upToDate: LocalDate,
        records: List<GpsAttendanceRecord>,
        approvedLeaves: List<LeaveApplication>,
    ): AttendanceSummaryStats {
        val monthPrefix = month.toString() // yyyy-MM
        val byDateEmployee = linkedMapOf<String, MutableMap<String, GpsAttendanceRecord>>()
        for (rec in records) {
            val dateIso = rec.effectiveDateIso()
            if (!dateIso.startsWith(monthPrefix)) continue
            val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: continue
            if (parsed.isAfter(upToDate)) continue
            val empKey = rec.employeeId.ifBlank { rec.userId.ifBlank { rec.id } }
            val dayMap = byDateEmployee.getOrPut(dateIso) { linkedMapOf() }
            val existing = dayMap[empKey]
            if (existing == null || statusPriority(rec.parsedAttendanceStatus()) > statusPriority(existing.parsedAttendanceStatus())) {
                dayMap[empKey] = rec
            }
        }

        var present = 0
        var late = 0
        var halfDay = 0
        var absent = 0
        var pendingValidation = 0
        var incomplete = 0
        var totalRecords = 0

        for ((_, dayMap) in byDateEmployee) {
            totalRecords += dayMap.size
            for (rec in dayMap.values) {
                when (rec.parsedAttendanceStatus()) {
                    AttendanceRecordStatus.PRESENT -> present++
                    AttendanceRecordStatus.LATE -> late++
                    AttendanceRecordStatus.HALF_DAY -> halfDay++
                    AttendanceRecordStatus.ABSENT, AttendanceRecordStatus.REJECTED -> absent++
                    AttendanceRecordStatus.PENDING_VALIDATION -> pendingValidation++
                    AttendanceRecordStatus.INCOMPLETE -> incomplete++
                }
            }
        }

        var onLeaveDays = 0
        val monthStart = month.atDay(1)
        var cursor = monthStart
        while (!cursor.isAfter(upToDate)) {
            val checkedInForDay = byDateEmployee[cursor.toString()]?.entries
                ?.filter { (_, r) ->
                    r.parsedAttendanceStatus() in setOf(
                        AttendanceRecordStatus.PRESENT,
                        AttendanceRecordStatus.LATE,
                        AttendanceRecordStatus.HALF_DAY,
                    ) || r.hasCheckIn()
                }
                ?.map { it.key }
                ?.toSet()
                ?: emptySet()

            onLeaveDays += approvedLeaves
                .filter { leave -> isDateWithinRange(cursor, leave.fromDate, leave.toDate) }
                .mapNotNull { it.employeeId.takeIf(String::isNotBlank) }
                .toSet()
                .count { it !in checkedInForDay }
            cursor = cursor.plusDays(1)
        }

        val totalAttended = present + late + halfDay
        val denominator = totalAttended + absent
        val ratePercent = if (denominator > 0) {
            ((totalAttended * 100.0) / denominator).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        return AttendanceSummaryStats(
            totalRecords = totalRecords,
            present = present,
            late = late,
            halfDay = halfDay,
            absent = absent,
            onLeave = onLeaveDays,
            pendingValidation = pendingValidation,
            incomplete = incomplete,
            attendanceRatePercent = ratePercent,
            available = true,
        )
    }

    internal fun computeDepartmentSummaries(
        employees: List<Employee>,
        departments: List<Department>,
        limit: Int = AdminDashboardConstants.MAX_DEPARTMENTS_SHOWN,
    ): List<DepartmentSummaryItem> {
        val deptMap = departments.associateBy { it.id }
        val counts = linkedMapOf<String, Triple<Int, Int, Int>>() // total, active, inactive

        for (dept in departments) {
            if (dept.isActive()) {
                counts.putIfAbsent(dept.id, Triple(0, 0, 0))
            }
        }

        for (emp in employees) {
            val key = emp.departmentId.ifBlank { UNASSIGNED_DEPT_ID }
            val (t, a, i) = counts[key] ?: Triple(0, 0, 0)
            val isActive = emp.isRecordActive()
            counts[key] = Triple(
                t + 1,
                a + if (isActive) 1 else 0,
                i + if (isActive) 0 else 1,
            )
        }

        return counts.entries
            .map { (deptId, triple) ->
                val dept = deptMap[deptId]
                DepartmentSummaryItem(
                    departmentId = deptId,
                    departmentName = when {
                        dept != null && dept.name.isNotBlank() -> dept.name
                        deptId == UNASSIGNED_DEPT_ID -> "Unassigned"
                        else -> deptId
                    },
                    departmentCode = dept?.code.orEmpty(),
                    totalEmployees = triple.first,
                    activeEmployees = triple.second,
                    inactiveEmployees = triple.third,
                )
            }
            .sortedWith(compareByDescending<DepartmentSummaryItem> { it.totalEmployees }.thenBy { it.departmentName.lowercase(Locale.ENGLISH) })
            .take(limit)
    }

    internal fun computeUpcomingBirthdays(
        today: LocalDate,
        employees: List<Employee>,
        departments: List<Department>,
        lookaheadDays: Int = AdminDashboardConstants.BIRTHDAY_LOOKAHEAD_DAYS,
        limit: Int = AdminDashboardConstants.MAX_UPCOMING_BIRTHDAYS,
    ): List<UpcomingBirthdayItem> {
        val deptNames = departments.associate { it.id to it.name }
        val items = mutableListOf<UpcomingBirthdayItem>()

        for (emp in employees) {
            if (!emp.isRecordActive()) continue
            val rawDob = emp.dateOfBirthIso?.trim().orEmpty()
            if (rawDob.isBlank()) continue
            val dob = runCatching { LocalDate.parse(rawDob) }.getOrNull() ?: continue

            var nextBirthday = resolveBirthdayInYear(dob, today.year)
            if (nextBirthday.isBefore(today)) {
                nextBirthday = resolveBirthdayInYear(dob, today.year + 1)
            }
            val daysUntil = ChronoUnit.DAYS.between(today, nextBirthday).toInt()
            if (daysUntil in 0..lookaheadDays) {
                items += UpcomingBirthdayItem(
                    employeeId = emp.id,
                    fullName = emp.fullName,
                    employeeCode = emp.employeeCode,
                    departmentName = deptNames[emp.departmentId].orEmpty(),
                    dateOfBirthIso = rawDob,
                    birthdayDateIso = nextBirthday.toString(),
                    daysUntil = daysUntil,
                )
            }
        }

        return items
            .sortedWith(compareBy<UpcomingBirthdayItem> { it.daysUntil }.thenBy { it.fullName.lowercase(Locale.ENGLISH) })
            .take(limit)
    }

    private fun resolveBirthdayInYear(dob: LocalDate, year: Int): LocalDate {
        val month = dob.monthValue
        val day = if (month == 2 && dob.dayOfMonth == 29 && !LocalDate.of(year, 1, 1).isLeapYear) {
            28
        } else {
            dob.dayOfMonth
        }
        return LocalDate.of(year, month, day)
    }

    private fun deduplicateRecordsForDate(
        records: List<GpsAttendanceRecord>,
        targetDateIso: String,
    ): Map<String, GpsAttendanceRecord> {
        val map = linkedMapOf<String, GpsAttendanceRecord>()
        for (rec in records) {
            if (rec.effectiveDateIso() != targetDateIso) continue
            val key = rec.employeeId.ifBlank { rec.userId.ifBlank { rec.id } }
            val existing = map[key]
            if (existing == null || statusPriority(rec.parsedAttendanceStatus()) > statusPriority(existing.parsedAttendanceStatus())) {
                map[key] = rec
            }
        }
        return map
    }

    private fun statusPriority(status: AttendanceRecordStatus): Int = when (status) {
        AttendanceRecordStatus.PRESENT -> 7
        AttendanceRecordStatus.LATE -> 6
        AttendanceRecordStatus.HALF_DAY -> 5
        AttendanceRecordStatus.PENDING_VALIDATION -> 4
        AttendanceRecordStatus.INCOMPLETE -> 3
        AttendanceRecordStatus.ABSENT -> 2
        AttendanceRecordStatus.REJECTED -> 1
    }

    private fun isDateWithinRange(date: LocalDate, fromIso: String, toIso: String): Boolean {
        val from = runCatching { LocalDate.parse(fromIso.trim()) }.getOrNull() ?: return false
        val to = runCatching { LocalDate.parse(toIso.trim().ifBlank { fromIso.trim() }) }.getOrNull() ?: from
        return !date.isBefore(from) && !date.isAfter(to)
    }

    private const val UNASSIGNED_DEPT_ID = "__unassigned__"
}
