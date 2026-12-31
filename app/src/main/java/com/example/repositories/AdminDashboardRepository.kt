package com.example.repositories

import com.example.data.local.AdminDashboardCacheDao
import com.example.data.local.AdminDashboardCacheEntity
import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.AdminDashboardCalculator
import com.example.models.AdminActivityItem
import com.example.models.AdminDashboardCallerAccess
import com.example.models.AdminDashboardConstants
import com.example.models.AdminDashboardSnapshot
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceSummaryStats
import com.example.models.AuditLog
import com.example.models.DailyAttendancePoint
import com.example.models.Department
import com.example.models.DepartmentSummaryItem
import com.example.models.Employee
import com.example.models.EmployeeSummaryStats
import com.example.models.GpsAttendanceRecord
import com.example.models.HrAccount
import com.example.models.LeaveApplication
import com.example.models.LoanApplication
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.PendingApprovalsSummary
import com.example.models.ProfileUpdateRequest
import com.example.models.ResignationApplication
import com.example.models.SupportRequest
import com.example.models.UpcomingBirthdayItem
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

interface AdminDashboardRepository {
    suspend fun loadCachedSnapshot(hospitalId: String, userId: String): AdminDashboardSnapshot?
    suspend fun fetchAndCacheSnapshot(
        access: AdminDashboardCallerAccess,
        todayIso: String = LocalDate.now().toString(),
    ): Result<AdminDashboardSnapshot>
    suspend fun clearCache(hospitalId: String, userId: String)
}

/**
 * Spark-Free Firebase implementation using bounded one-shot `.get()` queries
 * (no persistent snapshot listeners) plus Room caching in `admin_dashboard_cache`.
 * Every section is gated by [AdminDashboardCallerAccess] and isolated with `runCatching`
 * so a single denied/unavailable collection never fails the whole dashboard.
 */
class FirebaseAdminDashboardRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cacheDao: AdminDashboardCacheDao,
) : AdminDashboardRepository {

    override suspend fun loadCachedSnapshot(hospitalId: String, userId: String): AdminDashboardSnapshot? =
        withContext(Dispatchers.IO) {
            if (hospitalId.isBlank() || userId.isBlank()) return@withContext null
            val entity = cacheDao.getCache(cacheKey(hospitalId, userId)) ?: return@withContext null
            decodeSnapshot(entity.snapshotJson)?.copy(lastSyncedEpochMs = entity.lastSyncedEpochMs)
        }

    override suspend fun clearCache(hospitalId: String, userId: String) {
        withContext(Dispatchers.IO) {
            if (hospitalId.isNotBlank() && userId.isNotBlank()) {
                cacheDao.clearCache(cacheKey(hospitalId, userId))
            }
        }
    }

    override suspend fun fetchAndCacheSnapshot(
        access: AdminDashboardCallerAccess,
        todayIso: String,
    ): Result<AdminDashboardSnapshot> = runCatching {
        val currentUid = auth.currentUser?.uid.orEmpty()
        require(currentUid.isNotBlank()) { "Please sign in to load dashboard." }
        require(access.isAuthorizedDashboardRole) { "Dashboard access is restricted to Hospital Admin and HR Manager." }
        require(access.hospitalId.isNotBlank()) { "Hospital context is missing." }

        val hid = access.hospitalId
        val nowMs = System.currentTimeMillis()
        val effectiveAccess = if (access.uid.isBlank()) access.copy(uid = currentUid) else access

        var truncated = false

        val snapshot = coroutineScope {
            val employeesDeferred = if (effectiveAccess.canViewEmployees) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.employees(hid))
                            .limit(AdminDashboardConstants.EMPLOYEE_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(Employee::class.java) }
                    }
                }
            } else null

            val departmentsDeferred = if (effectiveAccess.canViewEmployees || effectiveAccess.canViewDepartments) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.departments(hid))
                            .limit(AdminDashboardConstants.DEPARTMENT_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(Department::class.java) }
                    }
                }
            } else null

            val hrAccountsDeferred = if (effectiveAccess.canManageHr) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.hrAccounts(hid))
                            .limit(AdminDashboardConstants.DEPARTMENT_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(HrAccount::class.java) }
                    }
                }
            } else null

            val attendanceDeferred = if (effectiveAccess.canViewAttendance) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.attendance(hid))
                            .limit(AdminDashboardConstants.ATTENDANCE_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(GpsAttendanceRecord::class.java) }
                    }
                }
            } else null

            val leaveDeferred = if (effectiveAccess.canViewLeave) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.leaveRequests(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(LeaveApplication::class.java) }
                    }
                }
            } else null

            val correctionsDeferred = if (effectiveAccess.canViewCorrections) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.attendanceCorrectionRequests(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(AttendanceCorrectionRequest::class.java) }
                    }
                }
            } else null

            val overtimeDeferred = if (effectiveAccess.canViewOvertime) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.overtimeRequests(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(OvertimeApplication::class.java) }
                    }
                }
            } else null

            val outdoorDutyDeferred = if (effectiveAccess.canViewOutdoorDuty) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.outdoorDutyRequests(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(OutdoorDutyRequest::class.java) }
                    }
                }
            } else null

            val profileUpdatesDeferred = if (effectiveAccess.canViewProfileRequests) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.profileUpdateRequests(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(ProfileUpdateRequest::class.java) }
                    }
                }
            } else null

            val loansDeferred = if (effectiveAccess.canViewLoans) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.loanApplications(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(LoanApplication::class.java) }
                    }
                }
            } else null

            val resignationsDeferred = if (effectiveAccess.canViewExit) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.resignationApplications(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(ResignationApplication::class.java) }
                    }
                }
            } else null

            val auditDeferred = if (effectiveAccess.canViewRecentActivities) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.auditLogs(hid))
                            .orderBy("createdAt", Query.Direction.DESCENDING)
                            .limit(AdminDashboardConstants.AUDIT_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(AuditLog::class.java) }
                    }
                }
            } else null

            val supportDeferred = if (effectiveAccess.canViewNotificationsHub) {
                async(Dispatchers.IO) {
                    runCatching {
                        db.collection(FirestorePaths.supportRequests(hid))
                            .limit(AdminDashboardConstants.REQUEST_QUERY_LIMIT)
                            .get()
                            .await()
                            .documents
                            .mapNotNull { doc -> doc.toObject(SupportRequest::class.java) }
                    }
                }
            } else null

            val empRes = employeesDeferred?.await()
            val deptRes = departmentsDeferred?.await()
            val hrRes = hrAccountsDeferred?.await()
            val attRes = attendanceDeferred?.await()
            val leaveRes = leaveDeferred?.await()
            val corrRes = correctionsDeferred?.await()
            val otRes = overtimeDeferred?.await()
            val odRes = outdoorDutyDeferred?.await()
            val profRes = profileUpdatesDeferred?.await()
            val loanRes = loansDeferred?.await()
            val resigRes = resignationsDeferred?.await()
            val auditRes = auditDeferred?.await()
            val supportRes = supportDeferred?.await()

            val employees = empRes?.getOrNull().orEmpty()
            val departments = deptRes?.getOrNull().orEmpty()
            val hrAccounts = hrRes?.getOrNull().orEmpty()
            val attendance = attRes?.getOrNull().orEmpty()
            val leaves = leaveRes?.getOrNull().orEmpty()
            val corrections = corrRes?.getOrNull().orEmpty()
            val overtimes = otRes?.getOrNull().orEmpty()
            val outdoorDuties = odRes?.getOrNull().orEmpty()
            val profileUpdates = profRes?.getOrNull().orEmpty()
            val loans = loanRes?.getOrNull().orEmpty()
            val resignations = resigRes?.getOrNull().orEmpty()
            val audits = auditRes?.getOrNull().orEmpty()
            val supports = supportRes?.getOrNull().orEmpty()

            if (employees.size.toLong() >= AdminDashboardConstants.EMPLOYEE_QUERY_LIMIT ||
                attendance.size.toLong() >= AdminDashboardConstants.ATTENDANCE_QUERY_LIMIT ||
                leaves.size.toLong() >= AdminDashboardConstants.REQUEST_QUERY_LIMIT ||
                corrections.size.toLong() >= AdminDashboardConstants.REQUEST_QUERY_LIMIT ||
                overtimes.size.toLong() >= AdminDashboardConstants.REQUEST_QUERY_LIMIT ||
                outdoorDuties.size.toLong() >= AdminDashboardConstants.REQUEST_QUERY_LIMIT ||
                loans.size.toLong() >= AdminDashboardConstants.REQUEST_QUERY_LIMIT ||
                resignations.size.toLong() >= AdminDashboardConstants.REQUEST_QUERY_LIMIT
            ) {
                truncated = true
            }

            AdminDashboardCalculator.buildSnapshot(
                access = effectiveAccess,
                todayIso = todayIso,
                employees = employees,
                departments = departments,
                hrAccounts = hrAccounts,
                attendanceRecords = attendance,
                leaveApplications = leaves,
                correctionRequests = corrections,
                overtimeApplications = overtimes,
                outdoorDutyRequests = outdoorDuties,
                profileUpdateRequests = profileUpdates,
                loanApplications = loans,
                resignationApplications = resignations,
                auditLogs = audits,
                supportRequests = supports,
                lastSyncedEpochMs = nowMs,
                dataTruncated = truncated,
                employeesAvailable = empRes?.isSuccess == true,
                attendanceAvailable = attRes?.isSuccess == true,
                hrAccountsAvailable = hrRes?.isSuccess == true,
                leaveAvailable = leaveRes?.isSuccess == true,
                correctionsAvailable = corrRes?.isSuccess == true,
                overtimeAvailable = otRes?.isSuccess == true,
                outdoorDutyAvailable = odRes?.isSuccess == true,
                profileRequestsAvailable = profRes?.isSuccess == true,
                loansAvailable = loanRes?.isSuccess == true,
                exitAvailable = resigRes?.isSuccess == true,
                activitiesAvailable = auditRes?.isSuccess == true,
                supportAvailable = supportRes?.isSuccess == true,
            )
        }

        withContext(Dispatchers.IO) {
            cacheDao.upsertCache(
                AdminDashboardCacheEntity(
                    cacheKey = cacheKey(hid, effectiveAccess.uid),
                    hospitalId = hid,
                    userId = effectiveAccess.uid,
                    snapshotJson = encodeSnapshot(snapshot),
                    lastSyncedEpochMs = nowMs,
                    updatedAtEpochMs = nowMs,
                ),
            )
        }

        snapshot
    }

    companion object {
        fun cacheKey(hospitalId: String, userId: String): String = "$hospitalId::$userId"

        fun encodeSnapshot(s: AdminDashboardSnapshot): String {
            val root = JSONObject()
            root.put("hospitalId", s.hospitalId)
            root.put("userId", s.userId)
            root.put("asOfDateIso", s.asOfDateIso)
            root.put("lastSyncedEpochMs", s.lastSyncedEpochMs)
            root.put("dataTruncated", s.dataTruncated)
            s.openSupportCount?.let { root.put("openSupportCount", it) }
            s.unreadNotificationsCount?.let { root.put("unreadNotificationsCount", it) }

            root.put("employees", JSONObject().apply {
                put("totalEmployees", s.employees.totalEmployees)
                put("activeEmployees", s.employees.activeEmployees)
                put("inactiveEmployees", s.employees.inactiveEmployees)
                put("onLeaveStatusEmployees", s.employees.onLeaveStatusEmployees)
                put("totalHrAccounts", s.employees.totalHrAccounts)
                put("activeHrAccounts", s.employees.activeHrAccounts)
                put("inactiveHrAccounts", s.employees.inactiveHrAccounts)
                put("pendingBackendHrAccounts", s.employees.pendingBackendHrAccounts)
                put("available", s.employees.available)
            })

            root.put("todayAttendance", encodeAttendance(s.todayAttendance))
            root.put("monthlyAttendance", encodeAttendance(s.monthlyAttendance))

            root.put("weeklyAttendance", JSONArray().apply {
                s.weeklyAttendance.forEach { p ->
                    put(JSONObject().apply {
                        put("dateIso", p.dateIso)
                        put("shortLabel", p.shortLabel)
                        put("present", p.present)
                        put("late", p.late)
                        put("absent", p.absent)
                        put("onLeave", p.onLeave)
                    })
                }
            })

            root.put("pendingApprovals", JSONObject().apply {
                s.pendingApprovals.leave?.let { put("leave", it) }
                s.pendingApprovals.attendanceCorrections?.let { put("attendanceCorrections", it) }
                s.pendingApprovals.overtime?.let { put("overtime", it) }
                s.pendingApprovals.outdoorDuty?.let { put("outdoorDuty", it) }
                s.pendingApprovals.profileUpdates?.let { put("profileUpdates", it) }
                s.pendingApprovals.loans?.let { put("loans", it) }
                s.pendingApprovals.resignations?.let { put("resignations", it) }
            })

            root.put("departmentSummaries", JSONArray().apply {
                s.departmentSummaries.forEach { d ->
                    put(JSONObject().apply {
                        put("departmentId", d.departmentId)
                        put("departmentName", d.departmentName)
                        put("departmentCode", d.departmentCode)
                        put("totalEmployees", d.totalEmployees)
                        put("activeEmployees", d.activeEmployees)
                        put("inactiveEmployees", d.inactiveEmployees)
                    })
                }
            })

            root.put("upcomingBirthdays", JSONArray().apply {
                s.upcomingBirthdays.forEach { b ->
                    put(JSONObject().apply {
                        put("employeeId", b.employeeId)
                        put("fullName", b.fullName)
                        put("employeeCode", b.employeeCode)
                        put("departmentName", b.departmentName)
                        put("dateOfBirthIso", b.dateOfBirthIso)
                        put("birthdayDateIso", b.birthdayDateIso)
                        put("daysUntil", b.daysUntil)
                    })
                }
            })

            root.put("recentActivities", JSONArray().apply {
                s.recentActivities.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id)
                        put("action", a.action)
                        put("summary", a.summary)
                        put("entityType", a.entityType)
                        put("timestampEpochMs", a.timestampEpochMs)
                    })
                }
            })

            return root.toString()
        }

        fun decodeSnapshot(raw: String): AdminDashboardSnapshot? = runCatching {
            val root = JSONObject(raw)
            val empObj = root.optJSONObject("employees") ?: JSONObject()
            val pendingObj = root.optJSONObject("pendingApprovals") ?: JSONObject()

            val weekly = buildList {
                val arr = root.optJSONArray("weeklyAttendance") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        DailyAttendancePoint(
                            dateIso = o.optString("dateIso"),
                            shortLabel = o.optString("shortLabel"),
                            present = o.optInt("present"),
                            late = o.optInt("late"),
                            absent = o.optInt("absent"),
                            onLeave = o.optInt("onLeave"),
                        ),
                    )
                }
            }

            val departments = buildList {
                val arr = root.optJSONArray("departmentSummaries") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        DepartmentSummaryItem(
                            departmentId = o.optString("departmentId"),
                            departmentName = o.optString("departmentName"),
                            departmentCode = o.optString("departmentCode"),
                            totalEmployees = o.optInt("totalEmployees"),
                            activeEmployees = o.optInt("activeEmployees"),
                            inactiveEmployees = o.optInt("inactiveEmployees"),
                        ),
                    )
                }
            }

            val birthdays = buildList {
                val arr = root.optJSONArray("upcomingBirthdays") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        UpcomingBirthdayItem(
                            employeeId = o.optString("employeeId"),
                            fullName = o.optString("fullName"),
                            employeeCode = o.optString("employeeCode"),
                            departmentName = o.optString("departmentName"),
                            dateOfBirthIso = o.optString("dateOfBirthIso"),
                            birthdayDateIso = o.optString("birthdayDateIso"),
                            daysUntil = o.optInt("daysUntil"),
                        ),
                    )
                }
            }

            val activities = buildList {
                val arr = root.optJSONArray("recentActivities") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AdminActivityItem(
                            id = o.optString("id"),
                            action = o.optString("action"),
                            summary = o.optString("summary"),
                            entityType = o.optString("entityType"),
                            timestampEpochMs = o.optLong("timestampEpochMs"),
                        ),
                    )
                }
            }

            AdminDashboardSnapshot(
                hospitalId = root.optString("hospitalId"),
                userId = root.optString("userId"),
                asOfDateIso = root.optString("asOfDateIso"),
                employees = EmployeeSummaryStats(
                    totalEmployees = empObj.optInt("totalEmployees"),
                    activeEmployees = empObj.optInt("activeEmployees"),
                    inactiveEmployees = empObj.optInt("inactiveEmployees"),
                    onLeaveStatusEmployees = empObj.optInt("onLeaveStatusEmployees"),
                    totalHrAccounts = empObj.optInt("totalHrAccounts"),
                    activeHrAccounts = empObj.optInt("activeHrAccounts"),
                    inactiveHrAccounts = empObj.optInt("inactiveHrAccounts"),
                    pendingBackendHrAccounts = empObj.optInt("pendingBackendHrAccounts"),
                    available = empObj.optBoolean("available", false),
                ),
                todayAttendance = decodeAttendance(root.optJSONObject("todayAttendance")),
                weeklyAttendance = weekly,
                monthlyAttendance = decodeAttendance(root.optJSONObject("monthlyAttendance")),
                pendingApprovals = PendingApprovalsSummary(
                    leave = if (pendingObj.has("leave")) pendingObj.optInt("leave") else null,
                    attendanceCorrections = if (pendingObj.has("attendanceCorrections")) pendingObj.optInt("attendanceCorrections") else null,
                    overtime = if (pendingObj.has("overtime")) pendingObj.optInt("overtime") else null,
                    outdoorDuty = if (pendingObj.has("outdoorDuty")) pendingObj.optInt("outdoorDuty") else null,
                    profileUpdates = if (pendingObj.has("profileUpdates")) pendingObj.optInt("profileUpdates") else null,
                    loans = if (pendingObj.has("loans")) pendingObj.optInt("loans") else null,
                    resignations = if (pendingObj.has("resignations")) pendingObj.optInt("resignations") else null,
                ),
                departmentSummaries = departments,
                upcomingBirthdays = birthdays,
                recentActivities = activities,
                openSupportCount = if (root.has("openSupportCount")) root.optInt("openSupportCount") else null,
                unreadNotificationsCount = if (root.has("unreadNotificationsCount")) root.optInt("unreadNotificationsCount") else null,
                lastSyncedEpochMs = root.optLong("lastSyncedEpochMs"),
                dataTruncated = root.optBoolean("dataTruncated", false),
            )
        }.getOrNull()

        private fun encodeAttendance(a: AttendanceSummaryStats): JSONObject = JSONObject().apply {
            put("totalRecords", a.totalRecords)
            put("present", a.present)
            put("late", a.late)
            put("halfDay", a.halfDay)
            put("absent", a.absent)
            put("onLeave", a.onLeave)
            put("pendingValidation", a.pendingValidation)
            put("incomplete", a.incomplete)
            put("attendanceRatePercent", a.attendanceRatePercent)
            put("available", a.available)
        }

        private fun decodeAttendance(o: JSONObject?): AttendanceSummaryStats {
            if (o == null) return AttendanceSummaryStats(available = false)
            return AttendanceSummaryStats(
                totalRecords = o.optInt("totalRecords"),
                present = o.optInt("present"),
                late = o.optInt("late"),
                halfDay = o.optInt("halfDay"),
                absent = o.optInt("absent"),
                onLeave = o.optInt("onLeave"),
                pendingValidation = o.optInt("pendingValidation"),
                incomplete = o.optInt("incomplete"),
                attendanceRatePercent = o.optInt("attendanceRatePercent"),
                available = o.optBoolean("available", false),
            )
        }
    }
}
