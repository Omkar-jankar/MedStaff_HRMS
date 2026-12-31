package com.example.repositories

import com.example.data.local.CachedReportSnapshotEntity
import com.example.data.local.ReportExportDao
import com.example.data.local.ReportExportHistoryEntity
import com.example.domain.usecase.ReportsEngine
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeExitRecord
import com.example.models.EmployeeLeaveBalance
import com.example.models.FinalSettlementRecord
import com.example.models.GeneratedReportData
import com.example.models.GpsAttendanceRecord
import com.example.models.HospitalAnnouncement
import com.example.models.LeaveApplication
import com.example.models.LoanAccount
import com.example.models.LoanApplication
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollRun
import com.example.models.ProfileUpdateRequest
import com.example.models.ReportBundleData
import com.example.models.ReportCallerAccess
import com.example.models.ReportColumnDef
import com.example.models.ReportColumnType
import com.example.models.ReportConstants
import com.example.models.CentralReportFilterState
import com.example.models.ReportRowData
import com.example.models.ReportSummaryMetric
import com.example.models.ReportType
import com.example.models.ResignationApplication
import com.example.models.SalarySlipRecord
import com.example.models.Shift
import com.example.models.ShiftAssignment
import com.example.services.GeneratedExportFile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

interface ReportsRepository {
    suspend fun loadReport(
        reportType: ReportType,
        access: ReportCallerAccess,
        filter: CentralReportFilterState,
        forceRefresh: Boolean = false,
    ): Result<GeneratedReportData>

    suspend fun loadFilterOptions(access: ReportCallerAccess): Triple<List<Employee>, List<Department>, List<Designation>>

    suspend fun recordExportHistory(
        access: ReportCallerAccess,
        report: GeneratedReportData,
        exportFile: GeneratedExportFile,
    ): Result<ReportExportHistoryEntity>

    suspend fun getExportHistory(hospitalId: String, userId: String): List<ReportExportHistoryEntity>

    suspend fun deleteExportHistory(exportId: String)
}

/**
 * Bounded one-shot Firestore repository for Phase 28 reports + Room v6 offline cache & export history.
 *
 * - Zero persistent listeners (low read cost, Firebase Spark Free compatible).
 * - Fetches ONLY the collections needed for the requested reportType.
 * - Employees strictly query their own records (matching firestore.rules self-read paths).
 * - Reuses existing collections; zero new Firestore collections or rule relaxations.
 */
class FirebaseReportsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val dao: ReportExportDao,
) : ReportsRepository {

    private fun hospRef(hospitalId: String) = db.collection("hospitals").document(hospitalId)

    private suspend inline fun <reified T> safeGetList(query: Query): List<T> =
        try {
            query.get().await().documents.mapNotNull { doc ->
                runCatching { doc.toObject(T::class.java) }.getOrNull()
            }
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun safeGetHospitalName(hospitalId: String, fallback: String): String {
        if (fallback.isNotBlank() && fallback != "Hospital") return fallback
        return try {
            val snap = hospRef(hospitalId).get().await()
            snap.getString("name")?.takeIf { it.isNotBlank() } ?: fallback.ifBlank { "Hospital" }
        } catch (_: Exception) {
            fallback.ifBlank { "Hospital" }
        }
    }

    override suspend fun loadFilterOptions(
        access: ReportCallerAccess,
    ): Triple<List<Employee>, List<Department>, List<Designation>> {
        val hid = access.hospitalId
        if (hid.isBlank()) return Triple(emptyList(), emptyList(), emptyList())
        val depts = safeGetList<Department>(hospRef(hid).collection("departments").limit(ReportConstants.MASTER_QUERY_LIMIT))
        val desigs = safeGetList<Designation>(hospRef(hid).collection("designations").limit(ReportConstants.MASTER_QUERY_LIMIT))
        val emps = if (access.isEmployee) {
            val empId = access.employeeId
            if (!empId.isNullOrBlank()) {
                try {
                    listOfNotNull(hospRef(hid).collection("employees").document(empId).get().await().toObject(Employee::class.java))
                } catch (_: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }
        } else {
            safeGetList<Employee>(hospRef(hid).collection("employees").limit(ReportConstants.EMPLOYEE_QUERY_LIMIT))
        }
        return Triple(emps, depts, desigs)
    }

    override suspend fun loadReport(
        reportType: ReportType,
        access: ReportCallerAccess,
        filter: CentralReportFilterState,
        forceRefresh: Boolean,
    ): Result<GeneratedReportData> = runCatching {
        val currentUid = auth.currentUser?.uid ?: access.uid
        require(access.hospitalId.isNotBlank() && currentUid.isNotBlank()) { "Authenticated hospital session required." }
        require(access.canAccessReport(reportType)) { "You do not have permission to view this report." }

        val resolvedHospitalName = safeGetHospitalName(access.hospitalId, access.hospitalName)
        val resolvedAccess = access.copy(uid = currentUid, hospitalName = resolvedHospitalName)
        val cacheKey = "${access.hospitalId}_${currentUid}_${reportType.name}"

        // Build targeted one-shot bundle for this report only
        val bundle = try {
            fetchBundleForReport(reportType, resolvedAccess, filter)
        } catch (ex: com.google.firebase.firestore.FirebaseFirestoreException) {
            if (ex.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                ex.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAUTHENTICATED
            ) {
                throw SecurityException("Access denied while loading report.", ex)
            }
            null
        } catch (_: Exception) {
            null
        }

        if (bundle != null) {
            val report = ReportsEngine.generateReport(
                reportType = reportType,
                access = resolvedAccess,
                bundle = bundle,
                filter = filter,
            )
            // Persist snapshot only for default/unfiltered or latest view for fast offline fallback
            runCatching {
                dao.upsertCachedSnapshot(
                    CachedReportSnapshotEntity(
                        cacheKey = cacheKey,
                        hospitalId = access.hospitalId,
                        userId = currentUid,
                        reportType = reportType.name,
                        payloadJson = serializeReport(report),
                        lastSyncedEpochMs = System.currentTimeMillis(),
                    ),
                )
            }
            report
        } else {
            val cached = dao.getCachedSnapshot(cacheKey)
                ?: error("Unable to load report data while offline and no cached snapshot exists.")
            val restored = runCatching { deserializeReport(cached.payloadJson, reportType) }.getOrElse {
                runCatching { dao.deleteCachedSnapshot(cacheKey) }
                error("Cached report snapshot was unreadable and has been cleared. Please reconnect and refresh.")
            }
            val stale = (System.currentTimeMillis() - cached.lastSyncedEpochMs) > ReportConstants.CACHE_STALE_MS
            restored.copy(
                isFromCache = true,
                isCacheStale = stale,
                lastSyncedEpochMs = cached.lastSyncedEpochMs,
            )
        }
    }

    private suspend fun fetchBundleForReport(
        reportType: ReportType,
        access: ReportCallerAccess,
        filter: CentralReportFilterState,
    ): ReportBundleData {
        val hid = access.hospitalId
        val root = hospRef(hid)
        val selfOnly = access.isEmployee
        val uid = access.uid
        val empId = access.employeeId.orEmpty()

        val needOrg = reportType in setOf(
            ReportType.EMP_MASTER, ReportType.EMP_ACTIVE_INACTIVE, ReportType.EMP_BY_DEPARTMENT,
            ReportType.EMP_BY_DESIGNATION, ReportType.EMP_JOINING, ReportType.EMP_EXIT,
            ReportType.ATT_DAILY, ReportType.ATT_MONTHLY, ReportType.ATT_PRESENT_ABSENT,
            ReportType.ATT_LATE_ARRIVAL, ReportType.ATT_HALF_DAY, ReportType.ATT_PERCENTAGE,
            ReportType.ATT_BY_EMPLOYEE, ReportType.ATT_BY_DEPARTMENT,
            ReportType.SH_DUTY_APPROVAL_STATUS, ReportType.PAY_BY_DEPARTMENT,
            ReportType.HR_PENDING_APPROVALS,
        )

        val departments = if (needOrg) {
            safeGetList<Department>(root.collection("departments").limit(ReportConstants.MASTER_QUERY_LIMIT))
        } else emptyList()

        val designations = if (reportType in setOf(ReportType.EMP_MASTER, ReportType.EMP_BY_DESIGNATION, ReportType.EMP_JOINING)) {
            safeGetList<Designation>(root.collection("designations").limit(ReportConstants.MASTER_QUERY_LIMIT))
        } else emptyList()

        val employees = if (reportType.category == com.example.models.ReportCategory.EMPLOYEE ||
            reportType in setOf(ReportType.ATT_DAILY, ReportType.ATT_BY_DEPARTMENT, ReportType.ATT_LATE_ARRIVAL, ReportType.ATT_HALF_DAY, ReportType.ATT_PRESENT_ABSENT)
        ) {
            if (selfOnly) {
                if (empId.isNotBlank()) {
                    try {
                        listOfNotNull(root.collection("employees").document(empId).get().await().toObject(Employee::class.java))
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
            } else {
                safeGetList<Employee>(root.collection("employees").limit(ReportConstants.EMPLOYEE_QUERY_LIMIT))
            }
        } else emptyList()

        val attendance = if (reportType.category == com.example.models.ReportCategory.ATTENDANCE) {
            val q = if (selfOnly) {
                root.collection("attendance").whereEqualTo("userId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("attendance").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<GpsAttendanceRecord>(q)
        } else emptyList()

        val corrections = if (reportType == ReportType.HR_PENDING_APPROVALS && !selfOnly) {
            safeGetList<AttendanceCorrectionRequest>(
                root.collection("attendanceCorrectionRequests").limit(ReportConstants.TRANSACTION_QUERY_LIMIT),
            )
        } else emptyList()

        val leaveApplications = if (reportType in setOf(
                ReportType.LV_HISTORY, ReportType.LV_MONTHLY_SUMMARY, ReportType.LV_STATUS_BREAKDOWN, ReportType.HR_PENDING_APPROVALS,
            )
        ) {
            val q = if (selfOnly) {
                root.collection("leaveRequests").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("leaveRequests").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<LeaveApplication>(q)
        } else emptyList()

        val leaveBalances = if (reportType == ReportType.LV_BALANCE) {
            if (selfOnly && empId.isNotBlank()) {
                try {
                    listOfNotNull(root.collection("leaveBalances").document(empId).get().await().toObject(EmployeeLeaveBalance::class.java))
                } catch (_: Exception) {
                    emptyList()
                }
            } else {
                safeGetList<EmployeeLeaveBalance>(root.collection("leaveBalances").limit(ReportConstants.EMPLOYEE_QUERY_LIMIT))
            }
        } else emptyList()

        val shifts = if (reportType == ReportType.SH_BY_EMPLOYEE) {
            safeGetList<Shift>(root.collection("shifts").limit(ReportConstants.MASTER_QUERY_LIMIT))
        } else emptyList()

        val shiftAssignments = if (reportType in setOf(ReportType.SH_ALLOCATION, ReportType.SH_BY_EMPLOYEE)) {
            val q = if (selfOnly) {
                root.collection("shiftAssignments").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("shiftAssignments").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<ShiftAssignment>(q)
        } else emptyList()

        val overtime = if (reportType in setOf(ReportType.SH_OVERTIME, ReportType.SH_DUTY_APPROVAL_STATUS, ReportType.HR_PENDING_APPROVALS)) {
            val q = if (selfOnly) {
                root.collection("overtimeRequests").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("overtimeRequests").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<OvertimeApplication>(q)
        } else emptyList()

        val outdoorDuty = if (reportType in setOf(ReportType.SH_OUTDOOR_DUTY, ReportType.SH_DUTY_APPROVAL_STATUS, ReportType.HR_PENDING_APPROVALS)) {
            val q = if (selfOnly) {
                root.collection("outdoorDutyRequests").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("outdoorDutyRequests").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<OutdoorDutyRequest>(q)
        } else emptyList()

        val payrollRuns = if (reportType in setOf(
                ReportType.PAY_MONTHLY_SUMMARY, ReportType.PAY_EMPLOYEE_STATEMENT, ReportType.PAY_BY_DEPARTMENT,
            ) && !selfOnly
        ) {
            safeGetList<PayrollRun>(root.collection("payrollRuns").limit(ReportConstants.MASTER_QUERY_LIMIT))
        } else emptyList()

        val payrollEmployees = if (reportType in setOf(ReportType.PAY_EMPLOYEE_STATEMENT, ReportType.PAY_BY_DEPARTMENT)) {
            if (selfOnly) {
                // Employees read finalized salarySlipRecords instead of payrollRuns subcollections per firestore.rules
                emptyList()
            } else {
                val targetRuns = if (filter.salaryPeriodCode.isNotBlank()) {
                    payrollRuns.filter { it.periodCode.equals(filter.salaryPeriodCode.trim(), true) }
                } else {
                    payrollRuns.take(6)
                }
                val acc = mutableListOf<PayrollEmployeeRecord>()
                targetRuns.forEach { run ->
                    acc.addAll(
                        safeGetList<PayrollEmployeeRecord>(
                            root.collection("payrollRuns").document(run.id).collection("employees").limit(ReportConstants.EMPLOYEE_QUERY_LIMIT),
                        ),
                    )
                }
                acc
            }
        } else emptyList()

        val salarySlips = if (reportType == ReportType.PAY_SALARY_SLIP ||
            (selfOnly && reportType == ReportType.PAY_EMPLOYEE_STATEMENT)
        ) {
            val q = if (selfOnly) {
                root.collection("salarySlipRecords").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("salarySlipRecords").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<SalarySlipRecord>(q)
        } else emptyList()

        val loanApplications = if (reportType == ReportType.HR_PENDING_APPROVALS && !selfOnly) {
            safeGetList<LoanApplication>(root.collection("loanApplications").limit(ReportConstants.TRANSACTION_QUERY_LIMIT))
        } else emptyList()

        val loanAccounts = if (reportType in setOf(ReportType.PAY_LOAN_REPORT, ReportType.PAY_SALARY_ADVANCE, ReportType.PAY_LOAN_RECOVERY)) {
            val q = if (selfOnly) {
                root.collection("loanAccounts").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("loanAccounts").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<LoanAccount>(q)
        } else emptyList()

        val resignations = if (reportType in setOf(ReportType.HR_RESIGNATION, ReportType.HR_PENDING_APPROVALS)) {
            val q = if (selfOnly) {
                root.collection("resignationApplications").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("resignationApplications").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<ResignationApplication>(q)
        } else emptyList()

        val exits = if (reportType == ReportType.EMP_EXIT) {
            val q = if (selfOnly) {
                root.collection("employeeExits").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("employeeExits").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<EmployeeExitRecord>(q)
        } else emptyList()

        val finalSettlements = if (reportType == ReportType.PAY_FINAL_SETTLEMENT) {
            val q = if (selfOnly) {
                root.collection("finalSettlements").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("finalSettlements").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<FinalSettlementRecord>(q)
        } else emptyList()

        val profileUpdates = if (reportType in setOf(ReportType.HR_PROFILE_UPDATES, ReportType.HR_PENDING_APPROVALS)) {
            val q = if (selfOnly) {
                root.collection("profileUpdateRequests").whereEqualTo("employeeUserId", uid).limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            } else {
                root.collection("profileUpdateRequests").limit(ReportConstants.TRANSACTION_QUERY_LIMIT)
            }
            safeGetList<ProfileUpdateRequest>(q)
        } else emptyList()

        val announcements = if (reportType == ReportType.HR_ANNOUNCEMENTS) {
            val q = if (selfOnly) {
                root.collection("announcements").whereEqualTo("status", "PUBLISHED").limit(ReportConstants.MASTER_QUERY_LIMIT)
            } else {
                root.collection("announcements").limit(ReportConstants.MASTER_QUERY_LIMIT)
            }
            safeGetList<HospitalAnnouncement>(q)
        } else emptyList()

        val auditLogs = if (reportType == ReportType.HR_ACTIVITY && !selfOnly) {
            safeGetList<AuditLog>(root.collection("auditLogs").limit(ReportConstants.AUDIT_QUERY_LIMIT))
        } else emptyList()

        // If employee requested PAY_EMPLOYEE_STATEMENT, map issued salarySlipRecords cleanly as read-only snapshots
        val mappedPayrollEmployees = if (selfOnly && reportType == ReportType.PAY_EMPLOYEE_STATEMENT && payrollEmployees.isEmpty()) {
            salarySlips.map { s ->
                PayrollEmployeeRecord(
                    id = s.id,
                    payrollRunId = s.payrollRunId,
                    periodCode = s.periodCode,
                    employeeId = s.employeeId,
                    employeeUserId = s.employeeUserId,
                    employeeCode = s.employeeCode,
                    employeeName = s.employeeName,
                    departmentId = s.departmentId,
                    designationId = s.designationId,
                    grossSalary = s.grossSalary,
                    totalDeductions = s.totalDeductions,
                    netSalary = s.netSalary,
                    approvalStatus = "FINALIZED",
                    paymentStatus = s.paymentStatus,
                    onHold = s.onHold,
                )
            }
        } else payrollEmployees

        return ReportBundleData(
            departments = departments,
            designations = designations,
            employees = employees,
            attendance = attendance,
            corrections = corrections,
            leaveApplications = leaveApplications,
            leaveBalances = leaveBalances,
            shifts = shifts,
            shiftAssignments = shiftAssignments,
            overtime = overtime,
            outdoorDuty = outdoorDuty,
            payrollRuns = payrollRuns,
            payrollEmployees = mappedPayrollEmployees,
            salarySlips = salarySlips,
            loanApplications = loanApplications,
            loanAccounts = loanAccounts,
            resignations = resignations,
            exits = exits,
            finalSettlements = finalSettlements,
            profileUpdates = profileUpdates,
            announcements = announcements,
            auditLogs = auditLogs,
            isFromCache = false,
            lastSyncedEpochMs = System.currentTimeMillis(),
        )
    }

    override suspend fun recordExportHistory(
        access: ReportCallerAccess,
        report: GeneratedReportData,
        exportFile: GeneratedExportFile,
    ): Result<ReportExportHistoryEntity> = runCatching {
        val uid = auth.currentUser?.uid ?: access.uid
        val now = System.currentTimeMillis()
        val entry = ReportExportHistoryEntity(
            exportId = "${report.reportType.name}_${exportFile.format.name}_$now",
            hospitalId = access.hospitalId,
            userId = uid,
            reportType = report.reportType.name,
            reportTitle = report.reportType.title,
            exportFormat = exportFile.format.name,
            fileName = exportFile.fileName,
            fileSizeBytes = exportFile.bytes.size.toLong(),
            rowCount = exportFile.rowCount,
            sha256Checksum = exportFile.sha256Checksum,
            filtersSummary = report.filtersSummary,
            createdAtEpochMs = now,
        )
        dao.insertExportRecord(entry)
        entry
    }

    override suspend fun getExportHistory(hospitalId: String, userId: String): List<ReportExportHistoryEntity> =
        if (hospitalId.isBlank() || userId.isBlank()) emptyList() else dao.getExportHistory(hospitalId, userId)

    override suspend fun deleteExportHistory(exportId: String) {
        dao.deleteExportRecord(exportId)
    }

    companion object {
        fun serializeReport(report: GeneratedReportData): String {
            val root = JSONObject()
            root.put("hospitalName", report.hospitalName)
            root.put("generatedAtIso", report.generatedAtIso)
            root.put("filtersSummary", report.filtersSummary)
            root.put("hasPendingRecords", report.hasPendingRecords)
            root.put("isSelfOnlyScope", report.isSelfOnlyScope)
            val colsArr = JSONArray()
            report.columns.forEach { c ->
                colsArr.put(
                    JSONObject()
                        .put("key", c.key)
                        .put("label", c.label)
                        .put("type", c.type.name)
                        .put("weight", c.weight.toDouble()),
                )
            }
            root.put("columns", colsArr)
            val rowsArr = JSONArray()
            report.rows.take(500).forEach { r ->
                val cellsArr = JSONArray()
                r.cells.forEach { cellsArr.put(it) }
                rowsArr.put(
                    JSONObject()
                        .put("id", r.id)
                        .put("cells", cellsArr)
                        .put("statusBadge", r.statusBadge)
                        .put("isFinalized", r.isFinalized),
                )
            }
            root.put("rows", rowsArr)
            val metricsArr = JSONArray()
            report.summaryMetrics.forEach { m ->
                metricsArr.put(JSONObject().put("label", m.label).put("value", m.value))
            }
            root.put("summaryMetrics", metricsArr)
            return root.toString()
        }

        fun deserializeReport(json: String, reportType: ReportType): GeneratedReportData {
            val root = JSONObject(json)
            val colsArr = root.optJSONArray("columns") ?: JSONArray()
            val cols = (0 until colsArr.length()).map { i ->
                val o = colsArr.getJSONObject(i)
                ReportColumnDef(
                    key = o.optString("key"),
                    label = o.optString("label"),
                    type = runCatching { ReportColumnType.valueOf(o.optString("type")) }.getOrDefault(ReportColumnType.TEXT),
                    weight = o.optDouble("weight", 1.0).toFloat(),
                )
            }
            val rowsArr = root.optJSONArray("rows") ?: JSONArray()
            val rows = (0 until rowsArr.length()).map { i ->
                val o = rowsArr.getJSONObject(i)
                val cArr = o.optJSONArray("cells") ?: JSONArray()
                val cells = (0 until cArr.length()).map { j -> cArr.optString(j) }
                ReportRowData(
                    id = o.optString("id"),
                    cells = cells,
                    statusBadge = o.optString("statusBadge"),
                    isFinalized = o.optBoolean("isFinalized", true),
                )
            }
            val mArr = root.optJSONArray("summaryMetrics") ?: JSONArray()
            val metrics = (0 until mArr.length()).map { i ->
                val o = mArr.getJSONObject(i)
                ReportSummaryMetric(o.optString("label"), o.optString("value"))
            }
            return GeneratedReportData(
                reportType = reportType,
                hospitalName = root.optString("hospitalName", "Hospital"),
                generatedAtIso = root.optString("generatedAtIso"),
                filtersSummary = root.optString("filtersSummary"),
                columns = cols,
                rows = rows,
                summaryMetrics = metrics,
                isFromCache = true,
                hasPendingRecords = root.optBoolean("hasPendingRecords", false),
                isSelfOnlyScope = root.optBoolean("isSelfOnlyScope", false),
            )
        }
    }
}
