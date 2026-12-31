package com.example.domain.usecase

import com.example.models.AttendanceRecordStatus
import com.example.models.GeneratedReportData
import com.example.models.LeaveRequestStatus
import com.example.models.LoanClosureStatus
import com.example.models.LoanTransactionType
import com.example.models.PayrollWorkflowStatus
import com.example.models.ReportBundleData
import com.example.models.ReportCallerAccess
import com.example.models.ReportColumnDef
import com.example.models.ReportColumnType
import com.example.models.CentralReportFilterState
import com.example.models.ReportFilterValidationResult
import com.example.models.ReportFilterValidator
import com.example.models.ReportRowData
import com.example.models.ReportSortDirection
import com.example.models.ReportSummaryMetric
import com.example.models.ReportType
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure JVM report aggregation, filtering, sorting, pagination, and RBAC scoping engine
 * for Phase 28 (36 centralized reports across 6 categories).
 *
 * - Reuses existing Phase 1–27 models only (zero duplicated business logic or mock data).
 * - Uses BigDecimal exclusively for all currency and percentage math.
 * - Never recalculates or modifies finalized payroll snapshots.
 */
object ReportsEngine {

    private val finalizedPayrollStatuses = setOf(
        PayrollWorkflowStatus.APPROVED.name,
        PayrollWorkflowStatus.FINALIZED.name,
        PayrollWorkflowStatus.PAID.name,
        PayrollWorkflowStatus.PARTIALLY_PAID.name,
        "LOCKED",
    )

    fun formatIsoDate(epochMs: Long?): String {
        if (epochMs == null || epochMs <= 0L) return ""
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
    }

    fun formatTimestampDate(ts: com.google.firebase.Timestamp?): String {
        if (ts == null) return ""
        return formatIsoDate(ts.toDate().time)
    }

    fun formatMinutes(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hrs = safe / 60
        val mins = safe % 60
        return if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
    }

    fun paiseToPlainRupees(paise: Long): String =
        BigDecimal.valueOf(paise).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP).toPlainString()

    fun paginate(rows: List<ReportRowData>, pageIndex: Int, pageSize: Int): List<ReportRowData> {
        if (rows.isEmpty() || pageSize <= 0) return emptyList()
        val safePage = pageIndex.coerceAtLeast(0)
        val start = safePage * pageSize
        if (start >= rows.size) return emptyList()
        return rows.subList(start, (start + pageSize).coerceAtMost(rows.size))
    }

    fun totalPages(totalRows: Int, pageSize: Int): Int {
        if (totalRows <= 0 || pageSize <= 0) return 1
        return ((totalRows - 1) / pageSize) + 1
    }

    fun generateReport(
        reportType: ReportType,
        access: ReportCallerAccess,
        bundle: ReportBundleData,
        filter: CentralReportFilterState = CentralReportFilterState(),
        generatedAtIso: String = formatIsoDate(System.currentTimeMillis()),
    ): GeneratedReportData {
        if (!access.canAccessReport(reportType)) {
            return GeneratedReportData(
                reportType = reportType,
                hospitalName = access.hospitalName.ifBlank { "Hospital" },
                generatedAtIso = generatedAtIso,
                filtersSummary = "Access restricted",
                columns = emptyList(),
                rows = emptyList(),
                summaryMetrics = listOf(ReportSummaryMetric("Status", "Unauthorized")),
                isFromCache = bundle.isFromCache,
                lastSyncedEpochMs = bundle.lastSyncedEpochMs,
                isSelfOnlyScope = access.isEmployee,
            )
        }
        val validation = ReportFilterValidator.validate(filter)
        if (validation is ReportFilterValidationResult.Invalid) {
            return GeneratedReportData(
                reportType = reportType,
                hospitalName = access.hospitalName.ifBlank { "Hospital" },
                generatedAtIso = generatedAtIso,
                filtersSummary = validation.message,
                columns = emptyList(),
                rows = emptyList(),
                summaryMetrics = listOf(ReportSummaryMetric("Validation Error", validation.message)),
                isFromCache = bundle.isFromCache,
                lastSyncedEpochMs = bundle.lastSyncedEpochMs,
                isSelfOnlyScope = access.isEmployee,
            )
        }

        val selfOnly = access.isEmployee
        val deptMap = bundle.departments.associateBy { it.id }
        val desigMap = bundle.designations.associateBy { it.id }
        val empMap = bundle.employees.associateBy { it.id }

        fun deptName(id: String?, fallback: String? = null): String =
            fallback?.takeIf { it.isNotBlank() }
                ?: id?.let { deptMap[it]?.name }?.takeIf { it.isNotBlank() }
                ?: id?.takeIf { it.isNotBlank() }
                ?: "-"

        fun desigName(id: String?, fallback: String? = null): String =
            fallback?.takeIf { it.isNotBlank() }
                ?: id?.let { desigMap[it]?.title }?.takeIf { it.isNotBlank() }
                ?: id?.takeIf { it.isNotBlank() }
                ?: "-"

        fun matchesSelf(empId: String?, userId: String?): Boolean {
            if (!selfOnly) return true
            val matchEmp = !access.employeeId.isNullOrBlank() && empId == access.employeeId
            val matchUid = access.uid.isNotBlank() && userId == access.uid
            return matchEmp || matchUid
        }

        fun matchesDate(dateIso: String?): Boolean {
            val d = dateIso?.trim().orEmpty().take(10)
            if (filter.dateFromIso.isNotBlank() && (d.isBlank() || d < filter.dateFromIso.trim())) return false
            if (filter.dateToIso.isNotBlank() && (d.isBlank() || d > filter.dateToIso.trim())) return false
            if (filter.monthYear.isNotBlank() && !d.startsWith(filter.monthYear.trim())) return false
            return true
        }

        fun matchesEmployee(empId: String?): Boolean =
            filter.employeeId.isBlank() || empId == filter.employeeId

        fun matchesDept(deptId: String?): Boolean =
            filter.departmentId.isBlank() || deptId == filter.departmentId

        fun matchesDesig(desigId: String?): Boolean =
            filter.designationId.isBlank() || desigId == filter.designationId

        fun matchesStatus(status: String?, target: String): Boolean {
            if (target.isBlank()) return true
            val raw = status.orEmpty().uppercase(Locale.US)
            val norm = target.trim().uppercase(Locale.US)
            return raw == norm || raw.contains(norm)
        }

        val scopedEmps = bundle.employees.filter {
            matchesSelf(it.id, it.userId) &&
                matchesEmployee(it.id) &&
                matchesDept(it.departmentId) &&
                matchesDesig(it.designationId)
        }

        val built = when (reportType) {
            // ── 1. EMPLOYEE REPORTS ──────────────────────────────────────────
            ReportType.EMP_MASTER -> {
                val cols = listOf(
                    ReportColumnDef("code", "Emp Code", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Full Name", ReportColumnType.TEXT, 1.5f),
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("desig", "Designation", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("joined", "Joining Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.8f),
                )
                val rows = scopedEmps.map { emp ->
                    val status = emp.employmentStatus.ifBlank { if (emp.active) "ACTIVE" else "INACTIVE" }
                    ReportRowData(
                        id = emp.id,
                        cells = listOf(
                            emp.employeeCode,
                            emp.fullName,
                            deptName(emp.departmentId),
                            desigName(emp.designationId),
                            emp.joiningDateIso,
                            status,
                        ),
                        statusBadge = status,
                        isFinalized = true,
                    )
                }
                val activeCount = scopedEmps.count { it.active && !it.employmentStatus.equals("INACTIVE", true) && !it.employmentStatus.equals("EXITED", true) }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Total Employees", scopedEmps.size.toString()),
                        ReportSummaryMetric("Active", activeCount.toString()),
                        ReportSummaryMetric("Inactive / Other", (scopedEmps.size - activeCount).toString()),
                    ),
                )
            }

            ReportType.EMP_ACTIVE_INACTIVE -> {
                val filtered = scopedEmps.filter {
                    val status = it.employmentStatus.ifBlank { if (it.active) "ACTIVE" else "INACTIVE" }
                    matchesStatus(status, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("code", "Emp Code", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Employee Name", ReportColumnType.TEXT, 1.5f),
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("type", "Type", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("status", "Employment Status", ReportColumnType.TEXT, 1.0f),
                )
                val rows = filtered.map { emp ->
                    val status = emp.employmentStatus.ifBlank { if (emp.active) "ACTIVE" else "INACTIVE" }
                    ReportRowData(
                        id = emp.id,
                        cells = listOf(emp.employeeCode, emp.fullName, deptName(emp.departmentId), emp.employmentType ?: "-", status),
                        statusBadge = status,
                        isFinalized = true,
                    )
                }
                val activeCnt = filtered.count { it.active && it.employmentStatus.equals("ACTIVE", true) }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Total Listed", filtered.size.toString()),
                        ReportSummaryMetric("Active", activeCnt.toString()),
                        ReportSummaryMetric("Inactive / Exited", (filtered.size - activeCnt).toString()),
                    ),
                )
            }

            ReportType.EMP_BY_DEPARTMENT -> {
                val groups = scopedEmps.groupBy { it.departmentId.ifBlank { "UNASSIGNED" } }
                val cols = listOf(
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.6f),
                    ReportColumnDef("total", "Total", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("active", "Active", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("inactive", "Inactive", ReportColumnType.NUMBER, 0.8f),
                    ReportColumnDef("ratio", "Active %", ReportColumnType.PERCENT, 0.8f),
                )
                val rows = groups.entries.map { (deptId, list) ->
                    val activeCnt = list.count { it.active && !it.employmentStatus.equals("EXITED", true) }
                    val pct = if (list.isEmpty()) BigDecimal.ZERO else BigDecimal(activeCnt * 100)
                        .divide(BigDecimal(list.size), 2, RoundingMode.HALF_UP)
                    ReportRowData(
                        id = deptId,
                        cells = listOf(deptName(deptId), list.size.toString(), activeCnt.toString(), (list.size - activeCnt).toString(), pct.toPlainString()),
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Departments", rows.size.toString()),
                        ReportSummaryMetric("Total Staff", scopedEmps.size.toString()),
                    ),
                )
            }

            ReportType.EMP_BY_DESIGNATION -> {
                val groups = scopedEmps.groupBy { it.designationId.ifBlank { "UNASSIGNED" } }
                val cols = listOf(
                    ReportColumnDef("desig", "Designation", ReportColumnType.TEXT, 1.7f),
                    ReportColumnDef("total", "Total", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("active", "Active", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("inactive", "Inactive", ReportColumnType.NUMBER, 0.8f),
                )
                val rows = groups.entries.map { (dId, list) ->
                    val activeCnt = list.count { it.active && !it.employmentStatus.equals("EXITED", true) }
                    ReportRowData(
                        id = dId,
                        cells = listOf(desigName(dId), list.size.toString(), activeCnt.toString(), (list.size - activeCnt).toString()),
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Designations", rows.size.toString()),
                        ReportSummaryMetric("Total Staff", scopedEmps.size.toString()),
                    ),
                )
            }

            ReportType.EMP_JOINING -> {
                val filtered = scopedEmps.filter { matchesDate(it.joiningDateIso) }
                val cols = listOf(
                    ReportColumnDef("code", "Emp Code", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Full Name", ReportColumnType.TEXT, 1.5f),
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("desig", "Designation", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("joined", "Joining Date", ReportColumnType.DATE, 0.95f),
                    ReportColumnDef("type", "Type", ReportColumnType.TEXT, 0.85f),
                )
                val rows = filtered.map { emp ->
                    ReportRowData(
                        id = emp.id,
                        cells = listOf(
                            emp.employeeCode,
                            emp.fullName,
                            deptName(emp.departmentId),
                            desigName(emp.designationId),
                            emp.joiningDateIso,
                            emp.employmentType ?: "-",
                        ),
                        statusBadge = emp.employmentStatus,
                    )
                }
                Triple(cols, rows, listOf(ReportSummaryMetric("Joiners Found", rows.size.toString())))
            }

            ReportType.EMP_EXIT -> {
                val filtered = bundle.exits.filter {
                    matchesSelf(it.employeeId, it.employeeUserId) &&
                        matchesEmployee(it.employeeId) &&
                        matchesDept(it.departmentId) &&
                        matchesDate(it.actualLastWorkingDateIso.ifBlank { it.expectedLastWorkingDateIso.ifBlank { it.resignationDateIso } }) &&
                        matchesStatus(it.exitStatus, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("num", "Exit #", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.4f),
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("lwd", "Last Working Date", ReportColumnType.DATE, 1.0f),
                    ReportColumnDef("status", "Exit Status", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("fnf", "F&F Status", ReportColumnType.TEXT, 0.9f),
                )
                val rows = filtered.map { ex ->
                    val finalized = ex.exitStatus.equals("EXIT_COMPLETED", true) || ex.exitStatus.equals("COMPLETED", true)
                    ReportRowData(
                        id = ex.id,
                        cells = listOf(
                            ex.exitNumber.ifBlank { ex.id.take(8) },
                            ex.employeeName,
                            deptName(ex.departmentId),
                            ex.actualLastWorkingDateIso.ifBlank { ex.expectedLastWorkingDateIso },
                            ex.exitStatus,
                            ex.finalSettlementStatus,
                        ),
                        statusBadge = ex.exitStatus,
                        isFinalized = finalized,
                    )
                }
                val completed = rows.count { it.isFinalized }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Total Exits", rows.size.toString()),
                        ReportSummaryMetric("Completed", completed.toString()),
                        ReportSummaryMetric("In Progress", (rows.size - completed).toString()),
                    ),
                )
            }

            // ── 2. ATTENDANCE REPORTS ────────────────────────────────────────
            ReportType.ATT_DAILY, ReportType.ATT_PRESENT_ABSENT, ReportType.ATT_LATE_ARRIVAL, ReportType.ATT_HALF_DAY -> {
                val base = bundle.attendance.filter { rec ->
                    matchesSelf(rec.employeeId, rec.userId) &&
                        matchesEmployee(rec.employeeId) &&
                        matchesDept(rec.departmentId ?: empMap[rec.employeeId]?.departmentId) &&
                        matchesDate(rec.effectiveDateIso()) &&
                        matchesStatus(rec.attendanceStatus.ifBlank { rec.status }, filter.attendanceStatus)
                }
                val filtered = when (reportType) {
                    ReportType.ATT_PRESENT_ABSENT -> base.filter {
                        val s = it.attendanceStatus.ifBlank { it.status }.uppercase(Locale.US)
                        s.contains("PRESENT") || s.contains("ABSENT")
                    }
                    ReportType.ATT_LATE_ARRIVAL -> base.filter { it.lateMinutes > 0 || it.attendanceStatus.equals("LATE", true) }
                    ReportType.ATT_HALF_DAY -> base.filter {
                        val s = it.attendanceStatus.ifBlank { it.status }.uppercase(Locale.US)
                        s.contains("HALF")
                    }
                    else -> base
                }
                val cols = listOf(
                    ReportColumnDef("date", "Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("code", "Code", ReportColumnType.TEXT, 0.75f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.35f),
                    ReportColumnDef("dept", "Dept", ReportColumnType.TEXT, 0.95f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.95f),
                    ReportColumnDef("work", "Work Mins", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("late", "Late Mins", ReportColumnType.NUMBER, 0.75f),
                )
                val rows = filtered.map { rec ->
                    val statusRaw = rec.attendanceStatus.ifBlank { rec.status }
                    val pending = statusRaw.contains("PENDING", true) || rec.validationStatus.contains("PENDING", true)
                    ReportRowData(
                        id = rec.id,
                        cells = listOf(
                            rec.effectiveDateIso(),
                            rec.employeeCode,
                            rec.employeeName,
                            deptName(rec.departmentId, rec.departmentName),
                            statusRaw,
                            rec.workingMinutes.toString(),
                            rec.lateMinutes.toString(),
                        ),
                        statusBadge = statusRaw,
                        isFinalized = !pending,
                    )
                }
                val presentCnt = filtered.count {
                    val s = it.attendanceStatus.ifBlank { it.status }.uppercase(Locale.US)
                    s == AttendanceRecordStatus.PRESENT.name || s.contains("PRESENT") || s == "LATE"
                }
                val lateCnt = filtered.count { it.lateMinutes > 0 }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Records", rows.size.toString()),
                        ReportSummaryMetric("Present", presentCnt.toString()),
                        ReportSummaryMetric("Late Marks", lateCnt.toString()),
                    ),
                )
            }

            ReportType.ATT_MONTHLY, ReportType.ATT_PERCENTAGE, ReportType.ATT_BY_EMPLOYEE -> {
                val filtered = bundle.attendance.filter { rec ->
                    matchesSelf(rec.employeeId, rec.userId) &&
                        matchesEmployee(rec.employeeId) &&
                        matchesDept(rec.departmentId ?: empMap[rec.employeeId]?.departmentId) &&
                        matchesDate(rec.effectiveDateIso()) &&
                        matchesStatus(rec.attendanceStatus.ifBlank { rec.status }, filter.attendanceStatus)
                }
                val grouped = filtered.groupBy { it.employeeId.ifBlank { it.employeeCode } }
                val cols = listOf(
                    ReportColumnDef("code", "Code", ReportColumnType.TEXT, 0.75f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.4f),
                    ReportColumnDef("present", "Present", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("absent", "Absent", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("half", "Half-Day", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("late", "Late", ReportColumnType.NUMBER, 0.65f),
                    ReportColumnDef("pct", "Attend %", ReportColumnType.PERCENT, 0.8f),
                )
                val rows = grouped.entries.map { (empKey, list) ->
                    val first = list.first()
                    var present = 0
                    var absent = 0
                    var half = 0
                    var late = 0
                    list.forEach { rec ->
                        val s = rec.attendanceStatus.ifBlank { rec.status }.uppercase(Locale.US)
                        when {
                            s.contains("HALF") -> half++
                            s.contains("ABSENT") -> absent++
                            s.contains("PRESENT") || s == "LATE" -> present++
                        }
                        if (rec.lateMinutes > 0) late++
                    }
                    val totalDays = BigDecimal(list.size)
                    val weightedPresent = BigDecimal(present).add(BigDecimal(half).multiply(BigDecimal("0.5")))
                    val pct = if (totalDays.signum() == 0) BigDecimal.ZERO else weightedPresent
                        .multiply(BigDecimal(100))
                        .divide(totalDays, 2, RoundingMode.HALF_UP)
                    ReportRowData(
                        id = empKey,
                        cells = listOf(
                            first.employeeCode,
                            first.employeeName,
                            present.toString(),
                            absent.toString(),
                            half.toString(),
                            late.toString(),
                            pct.toPlainString(),
                        ),
                    )
                }
                val avgPct = if (rows.isEmpty()) BigDecimal.ZERO else rows
                    .fold(BigDecimal.ZERO) { acc, r -> acc.add(SalarySlipFormatter.parseExact(r.cells[6])) }
                    .divide(BigDecimal(rows.size), 2, RoundingMode.HALF_UP)
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Employees", rows.size.toString()),
                        ReportSummaryMetric("Total Logs", filtered.size.toString()),
                        ReportSummaryMetric("Avg Attendance", "${avgPct.toPlainString()}%"),
                    ),
                )
            }

            ReportType.ATT_BY_DEPARTMENT -> {
                val filtered = bundle.attendance.filter { rec ->
                    matchesDept(rec.departmentId ?: empMap[rec.employeeId]?.departmentId) &&
                        matchesDate(rec.effectiveDateIso())
                }
                val grouped = filtered.groupBy { it.departmentId ?: empMap[it.employeeId]?.departmentId ?: "UNASSIGNED" }
                val cols = listOf(
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.5f),
                    ReportColumnDef("logs", "Records", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("present", "Present", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("absent", "Absent", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("half", "Half-Day", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("pct", "Attend %", ReportColumnType.PERCENT, 0.85f),
                )
                val rows = grouped.entries.map { (deptId, list) ->
                    val present = list.count {
                        val s = it.attendanceStatus.ifBlank { it.status }.uppercase(Locale.US)
                        s.contains("PRESENT") || s == "LATE"
                    }
                    val absent = list.count { it.attendanceStatus.ifBlank { it.status }.contains("ABSENT", true) }
                    val half = list.count { it.attendanceStatus.ifBlank { it.status }.contains("HALF", true) }
                    val weighted = BigDecimal(present).add(BigDecimal(half).multiply(BigDecimal("0.5")))
                    val pct = if (list.isEmpty()) BigDecimal.ZERO else weighted
                        .multiply(BigDecimal(100))
                        .divide(BigDecimal(list.size), 2, RoundingMode.HALF_UP)
                    ReportRowData(
                        id = deptId,
                        cells = listOf(deptName(deptId, list.first().departmentName), list.size.toString(), present.toString(), absent.toString(), half.toString(), pct.toPlainString()),
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Departments", rows.size.toString()),
                        ReportSummaryMetric("Total Logs", filtered.size.toString()),
                    ),
                )
            }

            // ── 3. LEAVE REPORTS ─────────────────────────────────────────────
            ReportType.LV_HISTORY, ReportType.LV_STATUS_BREAKDOWN -> {
                val filtered = bundle.leaveApplications.filter { lv ->
                    matchesSelf(lv.employeeId, lv.employeeUserId) &&
                        matchesEmployee(lv.employeeId) &&
                        matchesDept(lv.departmentId) &&
                        matchesDate(lv.fromDate) &&
                        matchesStatus(lv.requestStatus, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.35f),
                    ReportColumnDef("type", "Leave Type", ReportColumnType.TEXT, 0.95f),
                    ReportColumnDef("from", "From", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("to", "To", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("days", "Days", ReportColumnType.NUMBER, 0.65f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 1.0f),
                )
                val rows = filtered.map { lv ->
                    val finalized = lv.requestStatus in setOf(
                        LeaveRequestStatus.APPROVED.name,
                        LeaveRequestStatus.REJECTED.name,
                        LeaveRequestStatus.CANCELLED.name,
                    )
                    ReportRowData(
                        id = lv.id,
                        cells = listOf(
                            lv.employeeName,
                            lv.leaveCode.ifBlank { lv.leaveTypeName },
                            lv.fromDate,
                            lv.toDate,
                            BigDecimal.valueOf(lv.applicableLeaveDays).stripTrailingZeros().toPlainString(),
                            lv.requestStatus,
                        ),
                        statusBadge = lv.requestStatus,
                        isFinalized = finalized,
                    )
                }
                val totalDays = filtered.fold(BigDecimal.ZERO) { acc, l -> acc.add(BigDecimal.valueOf(l.applicableLeaveDays)) }
                    .setScale(1, RoundingMode.HALF_UP)
                val pending = filtered.count { it.requestStatus.contains("PENDING", true) }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Applications", rows.size.toString()),
                        ReportSummaryMetric("Total Days", totalDays.toPlainString()),
                        ReportSummaryMetric("Pending", pending.toString()),
                    ),
                )
            }

            ReportType.LV_MONTHLY_SUMMARY -> {
                val filtered = bundle.leaveApplications.filter { lv ->
                    matchesSelf(lv.employeeId, lv.employeeUserId) &&
                        matchesEmployee(lv.employeeId) &&
                        matchesDept(lv.departmentId) &&
                        matchesDate(lv.fromDate) &&
                        matchesStatus(lv.requestStatus, filter.approvalStatus)
                }
                val grouped = filtered.groupBy { "${it.fromDate.take(7)}|${it.leaveCode.ifBlank { it.leaveTypeName }}" }
                val cols = listOf(
                    ReportColumnDef("month", "Month", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("type", "Leave Type", ReportColumnType.TEXT, 1.2f),
                    ReportColumnDef("apps", "Applications", ReportColumnType.NUMBER, 0.85f),
                    ReportColumnDef("days", "Total Days", ReportColumnType.NUMBER, 0.85f),
                    ReportColumnDef("approved", "Approved", ReportColumnType.NUMBER, 0.8f),
                    ReportColumnDef("pending", "Pending", ReportColumnType.NUMBER, 0.8f),
                )
                val rows = grouped.entries.map { (key, list) ->
                    val (month, type) = key.split("|")
                    val days = list.fold(BigDecimal.ZERO) { acc, l -> acc.add(BigDecimal.valueOf(l.applicableLeaveDays)) }
                        .setScale(1, RoundingMode.HALF_UP)
                    val approved = list.count { it.requestStatus.equals("APPROVED", true) }
                    val pending = list.count { it.requestStatus.contains("PENDING", true) }
                    ReportRowData(
                        id = key,
                        cells = listOf(month.ifBlank { "-" }, type, list.size.toString(), days.toPlainString(), approved.toString(), pending.toString()),
                        isFinalized = pending == 0,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Month/Type Groups", rows.size.toString()),
                        ReportSummaryMetric("Applications", filtered.size.toString()),
                    ),
                )
            }

            ReportType.LV_BALANCE -> {
                val filtered = bundle.leaveBalances.filter { bal ->
                    matchesSelf(bal.employeeId, bal.employeeUserId) &&
                        matchesEmployee(bal.employeeId) &&
                        matchesDept(bal.departmentId)
                }
                val cols = listOf(
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.35f),
                    ReportColumnDef("type", "Leave Code", ReportColumnType.TEXT, 0.85f),
                    ReportColumnDef("opening", "Opening", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("accrued", "Accrued", ReportColumnType.NUMBER, 0.7f),
                    ReportColumnDef("used", "Used", ReportColumnType.NUMBER, 0.65f),
                    ReportColumnDef("avail", "Available", ReportColumnType.NUMBER, 0.75f),
                )
                val rows = mutableListOf<ReportRowData>()
                var totalAvailable = BigDecimal.ZERO
                filtered.forEach { bal ->
                    bal.buckets.forEach { (key, bucket) ->
                        val avail = BigDecimal.valueOf(bucket.computeAvailable()).setScale(1, RoundingMode.HALF_UP)
                        totalAvailable = totalAvailable.add(avail)
                        rows.add(
                            ReportRowData(
                                id = "${bal.employeeId}_$key",
                                cells = listOf(
                                    bal.employeeName.ifBlank { bal.employeeCode },
                                    bucket.leaveCode.ifBlank { key },
                                    BigDecimal.valueOf(bucket.openingBalance).setScale(1, RoundingMode.HALF_UP).toPlainString(),
                                    BigDecimal.valueOf(bucket.accruedLeave).setScale(1, RoundingMode.HALF_UP).toPlainString(),
                                    BigDecimal.valueOf(bucket.approvedLeaveUsed).setScale(1, RoundingMode.HALF_UP).toPlainString(),
                                    avail.toPlainString(),
                                ),
                            ),
                        )
                    }
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Employees", filtered.size.toString()),
                        ReportSummaryMetric("Balance Buckets", rows.size.toString()),
                        ReportSummaryMetric("Total Available", totalAvailable.toPlainString()),
                    ),
                )
            }

            // ── 4. SHIFT & DUTY REPORTS ──────────────────────────────────────
            ReportType.SH_ALLOCATION -> {
                val filtered = bundle.shiftAssignments.filter { sa ->
                    matchesSelf(sa.employeeId, sa.employeeUserId) &&
                        matchesEmployee(sa.employeeId) &&
                        matchesDept(sa.departmentId) &&
                        matchesDate(sa.startDateIso) &&
                        matchesStatus(sa.status, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.35f),
                    ReportColumnDef("shift", "Shift", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("start", "Start Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("end", "End Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("time", "Timing", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.85f),
                )
                val rows = filtered.map { sa ->
                    ReportRowData(
                        id = sa.id,
                        cells = listOf(sa.employeeName, sa.shiftName, sa.startDateIso, sa.endDateIso, "${sa.startTimeLocal}-${sa.endTimeLocal}", sa.status),
                        statusBadge = sa.status,
                    )
                }
                Triple(cols, rows, listOf(ReportSummaryMetric("Allocations", rows.size.toString())))
            }

            ReportType.SH_BY_EMPLOYEE -> {
                val filtered = bundle.shiftAssignments.filter { sa ->
                    matchesDept(sa.departmentId) && matchesDate(sa.startDateIso)
                }
                val grouped = filtered.groupBy { it.shiftName.ifBlank { it.shiftCode.ifBlank { "UNASSIGNED" } } }
                val cols = listOf(
                    ReportColumnDef("shift", "Shift", ReportColumnType.TEXT, 1.6f),
                    ReportColumnDef("count", "Assignments", ReportColumnType.NUMBER, 0.9f),
                    ReportColumnDef("unique", "Unique Staff", ReportColumnType.NUMBER, 0.9f),
                    ReportColumnDef("active", "Active", ReportColumnType.NUMBER, 0.8f),
                )
                val rows = grouped.entries.map { (shift, list) ->
                    ReportRowData(
                        id = shift,
                        cells = listOf(
                            shift,
                            list.size.toString(),
                            list.map { it.employeeId }.distinct().size.toString(),
                            list.count { it.isActive() }.toString(),
                        ),
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Shifts", rows.size.toString()),
                        ReportSummaryMetric("Total Assignments", filtered.size.toString()),
                    ),
                )
            }

            ReportType.SH_OVERTIME -> {
                val filtered = bundle.overtime.filter { ot ->
                    matchesSelf(ot.employeeId, ot.employeeUserId) &&
                        matchesEmployee(ot.employeeId) &&
                        matchesDept(ot.departmentId) &&
                        matchesDate(ot.otDate) &&
                        matchesStatus(ot.requestStatus, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("date", "OT Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.35f),
                    ReportColumnDef("cat", "Category", ReportColumnType.TEXT, 0.95f),
                    ReportColumnDef("req", "Req Mins", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("app", "App Mins", ReportColumnType.NUMBER, 0.75f),
                    ReportColumnDef("amt", "Amount (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.95f),
                )
                var totalAmt = BigDecimal.ZERO
                var totalMins = 0
                val rows = filtered.map { ot ->
                    val amtStr = paiseToPlainRupees(ot.calculatedAmountPaise)
                    totalAmt = totalAmt.add(SalarySlipFormatter.parseExact(amtStr))
                    totalMins += ot.approvedMinutes
                    val finalized = ot.requestStatus.equals("APPROVED", true) || ot.requestStatus.equals("REJECTED", true)
                    ReportRowData(
                        id = ot.id,
                        cells = listOf(ot.otDate, ot.employeeName, ot.otCategory, ot.requestedMinutes.toString(), ot.approvedMinutes.toString(), amtStr, ot.requestStatus),
                        statusBadge = ot.requestStatus,
                        isFinalized = finalized,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("OT Entries", rows.size.toString()),
                        ReportSummaryMetric("Approved Time", formatMinutes(totalMins)),
                        ReportSummaryMetric("Total OT Amount", SalarySlipFormatter.formatInrIndian(totalAmt.toPlainString())),
                    ),
                )
            }

            ReportType.SH_OUTDOOR_DUTY -> {
                val filtered = bundle.outdoorDuty.filter { od ->
                    matchesSelf(od.employeeId, od.employeeUserId) &&
                        matchesEmployee(od.employeeId) &&
                        matchesDept(od.departmentId) &&
                        matchesDate(od.dutyDateIso) &&
                        matchesStatus(od.status, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("date", "Duty Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("dest", "Destination", ReportColumnType.TEXT, 1.2f),
                    ReportColumnDef("mins", "Planned Mins", ReportColumnType.NUMBER, 0.8f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.95f),
                )
                val rows = filtered.map { od ->
                    val finalized = od.status.equals("APPROVED", true) || od.status.equals("REJECTED", true) || od.status.equals("COMPLETED", true)
                    ReportRowData(
                        id = od.id,
                        cells = listOf(od.dutyDateIso, od.employeeName, od.destination.ifBlank { od.purpose }, od.plannedDurationMinutes.toString(), od.status),
                        statusBadge = od.status,
                        isFinalized = finalized,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("OD Entries", rows.size.toString()),
                        ReportSummaryMetric("Pending", rows.count { !it.isFinalized }.toString()),
                    ),
                )
            }

            ReportType.SH_DUTY_APPROVAL_STATUS -> {
                val otRows = bundle.overtime.filter { ot ->
                    matchesSelf(ot.employeeId, ot.employeeUserId) &&
                        matchesEmployee(ot.employeeId) &&
                        matchesDept(ot.departmentId) &&
                        matchesDate(ot.otDate) &&
                        matchesStatus(ot.requestStatus, filter.approvalStatus)
                }.map { ot ->
                    ReportRowData(
                        id = "OT_${ot.id}",
                        cells = listOf("OVERTIME", ot.otDate, ot.employeeName, deptName(ot.departmentId), ot.otCategory, ot.requestStatus),
                        statusBadge = ot.requestStatus,
                        isFinalized = !ot.requestStatus.contains("PENDING", true),
                    )
                }
                val odRows = bundle.outdoorDuty.filter { od ->
                    matchesSelf(od.employeeId, od.employeeUserId) &&
                        matchesEmployee(od.employeeId) &&
                        matchesDept(od.departmentId) &&
                        matchesDate(od.dutyDateIso) &&
                        matchesStatus(od.status, filter.approvalStatus)
                }.map { od ->
                    ReportRowData(
                        id = "OD_${od.id}",
                        cells = listOf("OUTDOOR DUTY", od.dutyDateIso, od.employeeName, deptName(od.departmentId, od.departmentName), od.destination, od.status),
                        statusBadge = od.status,
                        isFinalized = !od.status.contains("PENDING", true),
                    )
                }
                val cols = listOf(
                    ReportColumnDef("kind", "Type", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("date", "Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("dept", "Dept", ReportColumnType.TEXT, 0.95f),
                    ReportColumnDef("detail", "Detail", ReportColumnType.TEXT, 1.05f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.95f),
                )
                val rows = otRows + odRows
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Total Requests", rows.size.toString()),
                        ReportSummaryMetric("Overtime", otRows.size.toString()),
                        ReportSummaryMetric("Outdoor Duty", odRows.size.toString()),
                    ),
                )
            }

            // ── 5. PAYROLL & FINANCE REPORTS (BIGDECIMAL ONLY, SNAPSHOTS) ────
            ReportType.PAY_MONTHLY_SUMMARY -> {
                val filtered = bundle.payrollRuns.filter { run ->
                    val periodMatch = filter.salaryPeriodCode.isBlank() || run.periodCode.equals(filter.salaryPeriodCode.trim(), true)
                    val monthMatch = filter.monthYear.isBlank() || run.periodCode.startsWith(filter.monthYear.trim())
                    val statusMatch = matchesStatus(run.status, filter.approvalStatus)
                    periodMatch && monthMatch && statusMatch
                }
                val cols = listOf(
                    ReportColumnDef("period", "Period", ReportColumnType.TEXT, 0.85f),
                    ReportColumnDef("status", "Run Status", ReportColumnType.TEXT, 0.95f),
                    ReportColumnDef("count", "Staff", ReportColumnType.NUMBER, 0.6f),
                    ReportColumnDef("gross", "Gross (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                    ReportColumnDef("ded", "Deductions (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                    ReportColumnDef("net", "Net (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                )
                var sumGross = BigDecimal.ZERO
                var sumDed = BigDecimal.ZERO
                var sumNet = BigDecimal.ZERO
                val rows = filtered.map { run ->
                    val g = SalarySlipFormatter.parseExact(run.totalGross)
                    val d = SalarySlipFormatter.parseExact(run.totalDeductions)
                    val n = SalarySlipFormatter.parseExact(run.totalNet)
                    sumGross = sumGross.add(g)
                    sumDed = sumDed.add(d)
                    sumNet = sumNet.add(n)
                    val finalized = run.status.uppercase(Locale.US) in finalizedPayrollStatuses
                    ReportRowData(
                        id = run.id,
                        cells = listOf(run.periodCode, run.status, run.employeeCount.toString(), g.toPlainString(), d.toPlainString(), n.toPlainString()),
                        statusBadge = if (finalized) "FINALIZED" else run.status,
                        isFinalized = finalized,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Payroll Runs", rows.size.toString()),
                        ReportSummaryMetric("Total Gross", SalarySlipFormatter.formatInrIndian(sumGross.toPlainString())),
                        ReportSummaryMetric("Total Deductions", SalarySlipFormatter.formatInrIndian(sumDed.toPlainString())),
                        ReportSummaryMetric("Total Net", SalarySlipFormatter.formatInrIndian(sumNet.toPlainString())),
                    ),
                )
            }

            ReportType.PAY_EMPLOYEE_STATEMENT -> {
                val filtered = bundle.payrollEmployees.filter { rec ->
                    matchesSelf(rec.employeeId, rec.employeeUserId) &&
                        matchesEmployee(rec.employeeId) &&
                        matchesDept(rec.departmentId) &&
                        (filter.salaryPeriodCode.isBlank() || rec.periodCode.equals(filter.salaryPeriodCode.trim(), true)) &&
                        matchesStatus(rec.approvalStatus.ifBlank { rec.paymentStatus }, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("period", "Period", ReportColumnType.TEXT, 0.75f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("gross", "Gross (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("ded", "Deductions (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("net", "Net (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("pay", "Payment", ReportColumnType.TEXT, 0.9f),
                )
                var sumNet = BigDecimal.ZERO
                var sumGross = BigDecimal.ZERO
                val rows = filtered.map { rec ->
                    val g = SalarySlipFormatter.parseExact(rec.grossSalary)
                    val d = SalarySlipFormatter.parseExact(rec.totalDeductions)
                    val n = SalarySlipFormatter.parseExact(rec.netSalary)
                    sumGross = sumGross.add(g)
                    sumNet = sumNet.add(n)
                    val finalized = rec.approvalStatus.uppercase(Locale.US) in finalizedPayrollStatuses || rec.paymentStatus.equals("PAID", true)
                    ReportRowData(
                        id = "${rec.payrollRunId}_${rec.id}",
                        cells = listOf(rec.periodCode, rec.employeeName, g.toPlainString(), d.toPlainString(), n.toPlainString(), if (rec.onHold) "ON_HOLD" else rec.paymentStatus),
                        statusBadge = if (rec.onHold) "ON_HOLD" else if (finalized) rec.paymentStatus else "DRAFT",
                        isFinalized = finalized,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Statements", rows.size.toString()),
                        ReportSummaryMetric("Gross Total", SalarySlipFormatter.formatInrIndian(sumGross.toPlainString())),
                        ReportSummaryMetric("Net Total", SalarySlipFormatter.formatInrIndian(sumNet.toPlainString())),
                    ),
                )
            }

            ReportType.PAY_SALARY_SLIP -> {
                val filtered = bundle.salarySlips.filter { slip ->
                    matchesSelf(slip.employeeId, slip.employeeUserId) &&
                        matchesEmployee(slip.employeeId) &&
                        matchesDept(slip.departmentId) &&
                        (filter.salaryPeriodCode.isBlank() || slip.periodCode.equals(filter.salaryPeriodCode.trim(), true)) &&
                        matchesStatus(slip.paymentStatus, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("slip", "Slip #", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("period", "Period", ReportColumnType.TEXT, 0.75f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("gross", "Gross (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("net", "Net (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.85f),
                )
                var sumNet = BigDecimal.ZERO
                val rows = filtered.map { s ->
                    val g = SalarySlipFormatter.parseExact(s.grossSalary)
                    val n = SalarySlipFormatter.parseExact(s.netSalary)
                    sumNet = sumNet.add(n)
                    ReportRowData(
                        id = s.id,
                        cells = listOf(s.slipNumber, s.periodCode, s.employeeName, g.toPlainString(), n.toPlainString(), if (s.onHold) "ON_HOLD" else s.paymentStatus),
                        statusBadge = if (s.onHold) "ON_HOLD" else s.paymentStatus,
                        isFinalized = true,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Issued Slips", rows.size.toString()),
                        ReportSummaryMetric("Net Total", SalarySlipFormatter.formatInrIndian(sumNet.toPlainString())),
                    ),
                )
            }

            ReportType.PAY_BY_DEPARTMENT -> {
                val filtered = bundle.payrollEmployees.filter { rec ->
                    matchesDept(rec.departmentId) &&
                        (filter.salaryPeriodCode.isBlank() || rec.periodCode.equals(filter.salaryPeriodCode.trim(), true)) &&
                        matchesStatus(rec.approvalStatus, filter.approvalStatus)
                }
                val grouped = filtered.groupBy { it.departmentId.ifBlank { "UNASSIGNED" } }
                val cols = listOf(
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.4f),
                    ReportColumnDef("count", "Staff", ReportColumnType.NUMBER, 0.65f),
                    ReportColumnDef("gross", "Gross (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                    ReportColumnDef("ded", "Deductions (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                    ReportColumnDef("net", "Net (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                )
                var grandNet = BigDecimal.ZERO
                val rows = grouped.entries.map { (deptId, list) ->
                    val g = list.fold(BigDecimal.ZERO) { acc, r -> acc.add(SalarySlipFormatter.parseExact(r.grossSalary)) }
                    val d = list.fold(BigDecimal.ZERO) { acc, r -> acc.add(SalarySlipFormatter.parseExact(r.totalDeductions)) }
                    val n = list.fold(BigDecimal.ZERO) { acc, r -> acc.add(SalarySlipFormatter.parseExact(r.netSalary)) }
                    grandNet = grandNet.add(n)
                    val allFinal = list.all { it.approvalStatus.uppercase(Locale.US) in finalizedPayrollStatuses }
                    ReportRowData(
                        id = deptId,
                        cells = listOf(deptName(deptId), list.size.toString(), g.toPlainString(), d.toPlainString(), n.toPlainString()),
                        isFinalized = allFinal,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Departments", rows.size.toString()),
                        ReportSummaryMetric("Total Net", SalarySlipFormatter.formatInrIndian(grandNet.toPlainString())),
                    ),
                )
            }

            ReportType.PAY_LOAN_REPORT, ReportType.PAY_SALARY_ADVANCE -> {
                val targetType = if (reportType == ReportType.PAY_LOAN_REPORT) {
                    LoanTransactionType.LOAN.name
                } else {
                    LoanTransactionType.SALARY_ADVANCE.name
                }
                val filtered = bundle.loanAccounts.filter { la ->
                    la.transactionType.equals(targetType, true) &&
                        matchesSelf(la.employeeId, la.employeeUserId) &&
                        matchesEmployee(la.employeeId) &&
                        matchesDept(la.departmentId) &&
                        matchesStatus(la.closureStatus, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("num", "Ref #", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("principal", "Principal (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("disb", "Disbursed (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("out", "Outstanding (INR)", ReportColumnType.CURRENCY_INR, 1.05f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.85f),
                )
                var sumOut = BigDecimal.ZERO
                var sumDisb = BigDecimal.ZERO
                val rows = filtered.map { la ->
                    val p = SalarySlipFormatter.parseExact(la.originalPrincipal)
                    val disb = SalarySlipFormatter.parseExact(la.disbursedAmount)
                    val out = SalarySlipFormatter.parseExact(la.totalOutstanding)
                    sumDisb = sumDisb.add(disb)
                    sumOut = sumOut.add(out)
                    ReportRowData(
                        id = la.id,
                        cells = listOf(la.loanNumber, la.employeeName, p.toPlainString(), disb.toPlainString(), out.toPlainString(), la.closureStatus),
                        statusBadge = la.closureStatus,
                        isFinalized = la.closureStatus.equals(LoanClosureStatus.CLOSED.name, true),
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Accounts", rows.size.toString()),
                        ReportSummaryMetric("Total Disbursed", SalarySlipFormatter.formatInrIndian(sumDisb.toPlainString())),
                        ReportSummaryMetric("Total Outstanding", SalarySlipFormatter.formatInrIndian(sumOut.toPlainString())),
                    ),
                )
            }

            ReportType.PAY_LOAN_RECOVERY -> {
                val filtered = bundle.loanAccounts.filter { la ->
                    matchesSelf(la.employeeId, la.employeeUserId) &&
                        matchesEmployee(la.employeeId) &&
                        matchesDept(la.departmentId) &&
                        matchesStatus(la.closureStatus, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("num", "Account #", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("payroll", "Payroll Repaid", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("manual", "Manual Repaid", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("out", "Outstanding", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.85f),
                )
                var sumRecovered = BigDecimal.ZERO
                var sumOut = BigDecimal.ZERO
                val rows = filtered.map { la ->
                    val pr = SalarySlipFormatter.parseExact(la.totalRepaidPayroll)
                    val mr = SalarySlipFormatter.parseExact(la.totalRepaidManual)
                    val out = SalarySlipFormatter.parseExact(la.totalOutstanding)
                    sumRecovered = sumRecovered.add(pr).add(mr)
                    sumOut = sumOut.add(out)
                    ReportRowData(
                        id = la.id,
                        cells = listOf(la.loanNumber, la.employeeName, pr.toPlainString(), mr.toPlainString(), out.toPlainString(), la.closureStatus),
                        statusBadge = la.closureStatus,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Accounts", rows.size.toString()),
                        ReportSummaryMetric("Total Recovered", SalarySlipFormatter.formatInrIndian(sumRecovered.toPlainString())),
                        ReportSummaryMetric("Remaining Balance", SalarySlipFormatter.formatInrIndian(sumOut.toPlainString())),
                    ),
                )
            }

            ReportType.PAY_FINAL_SETTLEMENT -> {
                val filtered = bundle.finalSettlements.filter { fs ->
                    matchesSelf(fs.employeeId, fs.employeeUserId) &&
                        matchesEmployee(fs.employeeId) &&
                        matchesDept(fs.departmentId) &&
                        matchesStatus(fs.status, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("num", "F&F #", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("earn", "Earnings (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("ded", "Deductions (INR)", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("net", "Net Payable", ReportColumnType.CURRENCY_INR, 1.0f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.9f),
                )
                var sumNet = BigDecimal.ZERO
                val rows = filtered.map { fs ->
                    val e = SalarySlipFormatter.parseExact(fs.totalEarnings)
                    val d = SalarySlipFormatter.parseExact(fs.totalDeductions)
                    val n = SalarySlipFormatter.parseExact(fs.netPayable)
                    sumNet = sumNet.add(n)
                    val finalized = fs.status.uppercase(Locale.US) in setOf("FINALIZED", "PAID", "APPROVED")
                    ReportRowData(
                        id = fs.id,
                        cells = listOf(fs.settlementNumber, fs.employeeName, e.toPlainString(), d.toPlainString(), n.toPlainString(), fs.status),
                        statusBadge = fs.status,
                        isFinalized = finalized,
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Settlements", rows.size.toString()),
                        ReportSummaryMetric("Total Net Payable", SalarySlipFormatter.formatInrIndian(sumNet.toPlainString())),
                    ),
                )
            }

            // ── 6. HR & ADMIN REPORTS ────────────────────────────────────────
            ReportType.HR_RESIGNATION -> {
                val filtered = bundle.resignations.filter { r ->
                    matchesSelf(r.employeeId, r.employeeUserId) &&
                        matchesEmployee(r.employeeId) &&
                        matchesDept(r.departmentId) &&
                        matchesDate(r.resignationDateIso) &&
                        matchesStatus(r.status, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("num", "App #", ReportColumnType.TEXT, 0.9f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("date", "Resigned On", ReportColumnType.DATE, 0.95f),
                    ReportColumnDef("notice", "Notice Days", ReportColumnType.NUMBER, 0.8f),
                    ReportColumnDef("lwd", "Proposed LWD", ReportColumnType.DATE, 0.95f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.95f),
                )
                val rows = filtered.map { r ->
                    ReportRowData(
                        id = r.id,
                        cells = listOf(
                            r.applicationNumber,
                            r.employeeName,
                            r.resignationDateIso,
                            r.calculatedNoticeDays.toString(),
                            r.confirmedLastWorkingDateIso.ifBlank { r.proposedLastWorkingDateIso },
                            r.status,
                        ),
                        statusBadge = r.status,
                        isFinalized = !r.status.contains("PENDING", true) && !r.status.equals("DRAFT", true),
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Resignations", rows.size.toString()),
                        ReportSummaryMetric("Pending", rows.count { !it.isFinalized }.toString()),
                    ),
                )
            }

            ReportType.HR_PENDING_APPROVALS -> {
                val rows = mutableListOf<ReportRowData>()
                bundle.leaveApplications.filter {
                    it.requestStatus.contains("PENDING", true) && matchesEmployee(it.employeeId) && matchesDept(it.departmentId) && matchesDate(it.fromDate)
                }.forEach {
                    rows.add(ReportRowData("LV_${it.id}", listOf("LEAVE", it.employeeName, deptName(it.departmentId), it.fromDate, it.requestStatus), it.requestStatus, false))
                }
                bundle.corrections.filter {
                    it.requestStatus.contains("PENDING", true) && matchesEmployee(it.employeeId) && matchesDept(it.departmentId) && matchesDate(it.attendanceDate)
                }.forEach {
                    rows.add(ReportRowData("COR_${it.id}", listOf("CORRECTION", it.employeeName, deptName(it.departmentId), it.attendanceDate, it.requestStatus), it.requestStatus, false))
                }
                bundle.overtime.filter {
                    it.requestStatus.contains("PENDING", true) && matchesEmployee(it.employeeId) && matchesDept(it.departmentId) && matchesDate(it.otDate)
                }.forEach {
                    rows.add(ReportRowData("OT_${it.id}", listOf("OVERTIME", it.employeeName, deptName(it.departmentId), it.otDate, it.requestStatus), it.requestStatus, false))
                }
                bundle.outdoorDuty.filter {
                    it.status.contains("PENDING", true) && matchesEmployee(it.employeeId) && matchesDept(it.departmentId) && matchesDate(it.dutyDateIso)
                }.forEach {
                    rows.add(ReportRowData("OD_${it.id}", listOf("OUTDOOR DUTY", it.employeeName, deptName(it.departmentId, it.departmentName), it.dutyDateIso, it.status), it.status, false))
                }
                bundle.loanApplications.filter {
                    it.status.contains("PENDING", true) && matchesEmployee(it.employeeId) && matchesDept(it.departmentId) && matchesDate(it.requestedDateIso)
                }.forEach {
                    rows.add(ReportRowData("LN_${it.id}", listOf("LOAN", it.employeeName, deptName(it.departmentId), it.requestedDateIso, it.status), it.status, false))
                }
                bundle.profileUpdates.filter {
                    it.status.contains("PENDING", true) && matchesEmployee(it.employeeId)
                }.forEach {
                    rows.add(ReportRowData("PF_${it.id}", listOf("PROFILE UPDATE", it.employeeName, "-", formatTimestampDate(it.createdAt), it.status), it.status, false))
                }
                bundle.resignations.filter {
                    it.status.contains("PENDING", true) && matchesEmployee(it.employeeId) && matchesDept(it.departmentId) && matchesDate(it.resignationDateIso)
                }.forEach {
                    rows.add(ReportRowData("EX_${it.id}", listOf("RESIGNATION", it.employeeName, deptName(it.departmentId), it.resignationDateIso, it.status), it.status, false))
                }
                val cols = listOf(
                    ReportColumnDef("module", "Module", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.35f),
                    ReportColumnDef("dept", "Department", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("date", "Ref Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 1.1f),
                )
                Triple(cols, rows, listOf(ReportSummaryMetric("Total Pending Items", rows.size.toString())))
            }

            ReportType.HR_PROFILE_UPDATES -> {
                val filtered = bundle.profileUpdates.filter { pf ->
                    matchesSelf(pf.employeeId, pf.employeeUserId) &&
                        matchesEmployee(pf.employeeId) &&
                        matchesDate(formatTimestampDate(pf.createdAt)) &&
                        matchesStatus(pf.status, filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("code", "Code", ReportColumnType.TEXT, 0.8f),
                    ReportColumnDef("name", "Employee", ReportColumnType.TEXT, 1.3f),
                    ReportColumnDef("fields", "Changed Fields", ReportColumnType.TEXT, 1.4f),
                    ReportColumnDef("date", "Requested", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.9f),
                )
                val rows = filtered.map { pf ->
                    ReportRowData(
                        id = pf.id,
                        cells = listOf(
                            pf.employeeCode,
                            pf.employeeName,
                            pf.fieldChanges.keys.joinToString(", ").ifBlank { "-" },
                            formatTimestampDate(pf.createdAt),
                            pf.status,
                        ),
                        statusBadge = pf.status,
                        isFinalized = !pf.status.contains("PENDING", true),
                    )
                }
                Triple(cols, rows, listOf(ReportSummaryMetric("Requests", rows.size.toString())))
            }

            ReportType.HR_ANNOUNCEMENTS -> {
                val filtered = bundle.announcements.filter { an ->
                    matchesDate(formatTimestampDate(an.createdAt)) &&
                        matchesStatus(an.effectiveStatus(), filter.approvalStatus)
                }
                val cols = listOf(
                    ReportColumnDef("title", "Title", ReportColumnType.TEXT, 1.6f),
                    ReportColumnDef("cat", "Category", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("prio", "Priority", ReportColumnType.TEXT, 0.75f),
                    ReportColumnDef("aud", "Audience", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("reads", "Reads", ReportColumnType.NUMBER, 0.65f),
                    ReportColumnDef("status", "Status", ReportColumnType.TEXT, 0.85f),
                )
                val rows = filtered.map { an ->
                    val status = an.effectiveStatus()
                    ReportRowData(
                        id = an.id,
                        cells = listOf(an.title, an.category, an.priority, an.effectiveAudience(), an.readCount.toString(), status),
                        statusBadge = status,
                        isFinalized = status == "PUBLISHED",
                    )
                }
                Triple(
                    cols,
                    rows,
                    listOf(
                        ReportSummaryMetric("Announcements", rows.size.toString()),
                        ReportSummaryMetric("Published", filtered.count { it.effectiveStatus() == "PUBLISHED" }.toString()),
                    ),
                )
            }

            ReportType.HR_ACTIVITY -> {
                val filtered = bundle.auditLogs.filter { al ->
                    matchesDate(formatTimestampDate(al.createdAt))
                }
                val cols = listOf(
                    ReportColumnDef("date", "Date", ReportColumnType.DATE, 0.9f),
                    ReportColumnDef("action", "Action", ReportColumnType.TEXT, 1.1f),
                    ReportColumnDef("entity", "Entity", ReportColumnType.TEXT, 1.0f),
                    ReportColumnDef("summary", "Summary", ReportColumnType.TEXT, 1.9f),
                )
                val rows = filtered.map { al ->
                    ReportRowData(
                        id = al.id,
                        cells = listOf(formatTimestampDate(al.createdAt), al.action, al.entityType, al.summary),
                    )
                }
                Triple(cols, rows, listOf(ReportSummaryMetric("Activity Entries", rows.size.toString())))
            }
        }

        val (cols, rawRows, baseMetrics) = built
        val stale = bundle.isFromCache && bundle.lastSyncedEpochMs > 0L &&
            (System.currentTimeMillis() - bundle.lastSyncedEpochMs) > com.example.models.ReportConstants.CACHE_STALE_MS

        val baseReport = GeneratedReportData(
            reportType = reportType,
            hospitalName = access.hospitalName.ifBlank { "Hospital" },
            generatedAtIso = generatedAtIso,
            filtersSummary = filter.toSummaryString(
                employeeName = filter.employeeId.takeIf { it.isNotBlank() }?.let { empMap[it]?.fullName },
                departmentName = filter.departmentId.takeIf { it.isNotBlank() }?.let { deptMap[it]?.name },
                designationName = filter.designationId.takeIf { it.isNotBlank() }?.let { desigMap[it]?.title },
            ),
            columns = cols,
            rows = rawRows,
            summaryMetrics = baseMetrics,
            isFromCache = bundle.isFromCache,
            isCacheStale = stale,
            lastSyncedEpochMs = bundle.lastSyncedEpochMs,
            hasPendingRecords = rawRows.any { !it.isFinalized },
            isSelfOnlyScope = selfOnly,
        )
        return applySearchAndSort(
            baseReport = baseReport,
            searchQuery = filter.searchQuery,
            sortColumnIndex = filter.sortColumnIndex,
            sortDirection = filter.sortDirection,
        )
    }

    /**
     * Pure-JVM in-memory search & type-aware sort over an already loaded report dataset.
     * Eliminates redundant Firestore reads on every keystroke or column sort tap.
     */
    fun applySearchAndSort(
        baseReport: GeneratedReportData,
        searchQuery: String,
        sortColumnIndex: Int,
        sortDirection: ReportSortDirection,
    ): GeneratedReportData {
        val cols = baseReport.columns
        val rawRows = baseReport.rows
        val query = searchQuery.trim().lowercase(Locale.US)
        val searchedRows = if (query.isBlank()) rawRows else rawRows.filter { row ->
            row.cells.any { it.lowercase(Locale.US).contains(query) } || row.statusBadge.lowercase(Locale.US).contains(query)
        }
        val sortedRows = if (cols.isEmpty() || searchedRows.size <= 1) {
            searchedRows
        } else {
            val colIdx = sortColumnIndex.coerceIn(0, cols.lastIndex)
            val colType = cols[colIdx].type
            val comparator = Comparator<ReportRowData> { a, b ->
                val av = a.cells.getOrElse(colIdx) { "" }
                val bv = b.cells.getOrElse(colIdx) { "" }
                when (colType) {
                    ReportColumnType.NUMBER, ReportColumnType.CURRENCY_INR, ReportColumnType.PERCENT ->
                        SalarySlipFormatter.parseExact(av).compareTo(SalarySlipFormatter.parseExact(bv))
                    ReportColumnType.DATE, ReportColumnType.TEXT ->
                        av.compareTo(bv, ignoreCase = true)
                }
            }
            if (sortDirection == ReportSortDirection.DESC) {
                searchedRows.sortedWith(comparator.reversed())
            } else {
                searchedRows.sortedWith(comparator)
            }
        }
        val cleanedBaseMetrics = baseReport.summaryMetrics.filterNot { it.label == "Matching Rows" }
        val metrics = if (query.isNotBlank() && sortedRows.size != rawRows.size) {
            cleanedBaseMetrics + ReportSummaryMetric("Matching Rows", sortedRows.size.toString())
        } else {
            cleanedBaseMetrics
        }
        return baseReport.copy(
            rows = sortedRows,
            summaryMetrics = metrics,
            hasPendingRecords = sortedRows.any { !it.isFinalized },
        )
    }
}
