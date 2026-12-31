package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.domain.usecase.LeaveManagementPolicy
import com.example.models.CalendarEntityStatus
import com.example.models.CalendarScopeType
import com.example.models.DutyEntryStatus
import com.example.models.DutyRosterEntry
import com.example.models.Employee
import com.example.models.EmployeeLeaveBalance
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.HrPermissions
import com.example.models.LeaveAccrualFrequency
import com.example.models.LeaveAccrualRun
import com.example.models.LeaveApplicationFormInput
import com.example.models.LeaveApprovalMode
import com.example.models.LeaveEmployeeTab
import com.example.models.LeaveHalfDayType
import com.example.models.LeaveHospitalConfig
import com.example.models.LeavePolicyDefinition
import com.example.models.LeavePolicyFormInput
import com.example.models.LeaveReportType
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.LeaveTypeBalanceBucket
import com.example.models.LeaveTypeDefinition
import com.example.models.LeaveTypeFormInput
import com.example.models.LeaveWorkspaceTab
import com.example.models.LeaveYearType
import com.example.models.PayrollRecord
import com.example.models.PayrollStatus
import com.example.models.ShiftAssignment
import com.example.models.StaffingRequirement
import com.example.models.SupportingDocStatus
import com.example.models.SupportingDocumentMeta
import com.example.models.UserRole
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffPolicy
import com.example.presentation.leave.AdminLeaveDashboardScreen
import com.example.presentation.leave.EmployeeLeaveScreen
import com.example.presentation.leave.LeaveUiState
import com.example.repositories.LeaveCallerAccess
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LeaveManagementPhase18Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val hospA = "hosp_a"
    private val hospB = "hosp_b"
    private val empUid = "emp_uid_1"
    private val hrUid = "hr_uid_1"
    private val adminUid = "admin_uid_1"

    private fun sampleEmployee(
        id: String = "emp_1",
        hospitalId: String = hospA,
        userId: String = empUid,
        departmentId: String = "dept_icu",
        employmentType: String = "FULL_TIME",
        joiningDateIso: String = "2026-01-01",
        status: String = "ACTIVE",
        active: Boolean = true,
        gender: String? = "FEMALE",
    ) = Employee(
        id = id,
        hospitalId = hospitalId,
        userId = userId,
        employeeCode = "EMP-001",
        fullName = "Dr. Meera Kulkarni",
        departmentId = departmentId,
        employmentType = employmentType,
        joiningDateIso = joiningDateIso,
        employmentStatus = status,
        active = active,
        gender = gender,
    )

    private fun sampleType(
        id: String = "lt_cl",
        code: String = "CL",
        name: String = "Casual Leave",
        paid: Boolean = true,
        docReq: Boolean = false,
        active: Boolean = true,
    ) = LeaveTypeDefinition(
        id = id,
        hospitalId = hospA,
        name = name,
        code = code,
        paid = paid,
        supportingDocumentRequired = docReq,
        active = active,
        status = if (active) CalendarEntityStatus.ACTIVE.name else CalendarEntityStatus.INACTIVE.name,
    )

    private fun samplePolicy(
        id: String = "pol_cl_2026",
        leaveTypeId: String = "lt_cl",
        annual: Double = 12.0,
        freq: LeaveAccrualFrequency = LeaveAccrualFrequency.MONTHLY,
        maxAccum: Double = 18.0,
        carryForward: Boolean = true,
        cfLimit: Double = 6.0,
        expiry: Boolean = true,
        minDays: Double = 0.5,
        maxConsec: Double = 5.0,
        notice: Int = 1,
        probationEligible: Boolean = true,
        halfDayAllowed: Boolean = true,
        backdated: Boolean = false,
        emergency: Boolean = true,
        postFactoWindow: Int = 3,
        docReq: Boolean = false,
        negativeAllowed: Boolean = false,
        includeHolidays: Boolean = false,
        includeWeeklyOffs: Boolean = false,
        paid: Boolean = true,
        maxPending: Int = 3,
        fromIso: String = "2026-01-01",
        toIso: String = "2026-12-31",
    ) = LeavePolicyDefinition(
        id = id,
        hospitalId = hospA,
        leaveTypeId = leaveTypeId,
        leaveTypeName = "Casual Leave",
        leaveCode = "CL",
        annualEntitlementDays = annual,
        accrualFrequency = freq.name,
        maxAccumulationDays = maxAccum,
        carryForwardAllowed = carryForward,
        carryForwardLimitDays = cfLimit,
        expiryEnabled = expiry,
        minApplicationDays = minDays,
        maxConsecutiveLeaveDays = maxConsec,
        advanceApplicationNoticeDays = notice,
        probationEligible = probationEligible,
        halfDayAllowed = halfDayAllowed,
        backdatedLeaveAllowed = backdated,
        emergencyLeaveAllowed = emergency,
        postFactoWindowDays = postFactoWindow,
        supportingDocumentRequired = docReq,
        allowNegativeBalance = negativeAllowed,
        includeHolidaysInLeaveDays = includeHolidays,
        includeWeeklyOffsInLeaveDays = includeWeeklyOffs,
        paid = paid,
        maxPendingRequests = maxPending,
        effectiveFromIso = fromIso,
        effectiveToIso = toIso,
        status = CalendarEntityStatus.ACTIVE.name,
    )

    private fun sampleBalance(
        opening: Double = 2.0,
        accrued: Double = 6.0,
        carryForward: Double = 1.0,
        adjustments: Double = 0.5,
        used: Double = 3.0,
        pending: Double = 2.0,
        paid: Boolean = true,
        lastKey: String? = null,
    ): EmployeeLeaveBalance {
        val bucket = LeaveTypeBalanceBucket(
            leaveTypeId = "lt_cl",
            leaveCode = "CL",
            leaveTypeName = "Casual Leave",
            paid = paid,
            openingBalance = opening,
            accruedLeave = accrued,
            carryForward = carryForward,
            approvedAdjustments = adjustments,
            approvedLeaveUsed = used,
            pendingLeave = pending,
            lastAccrualKey = lastKey,
        )
        return EmployeeLeaveBalance(
            employeeId = "emp_1",
            hospitalId = hospA,
            employeeUserId = empUid,
            employeeCode = "EMP-001",
            employeeName = "Dr. Meera Kulkarni",
            leaveYearLabel = "2026",
            buckets = mapOf("lt_cl" to bucket.copy(availableBalance = bucket.computeAvailable())),
        )
    }

    private fun sampleRequest(
        id: String = "lr_1",
        status: LeaveRequestStatus = LeaveRequestStatus.PENDING_HR_VERIFICATION,
        mode: LeaveApprovalMode = LeaveApprovalMode.HR_THEN_ADMIN,
        employeeId: String = "emp_1",
        employeeUserId: String = empUid,
        submittedByUid: String = empUid,
        fromDate: String = "2026-12-29",
        toDate: String = "2026-12-30",
        days: Double = 2.0,
        paid: Boolean = true,
        emergency: Boolean = false,
        reason: String = "Family medical appointment",
    ) = LeaveApplication(
        id = id,
        hospitalId = hospA,
        employeeId = employeeId,
        employeeUserId = employeeUserId,
        employeeCode = "EMP-001",
        employeeName = "Dr. Meera Kulkarni",
        departmentId = "dept_icu",
        departmentName = "ICU",
        leaveTypeId = "lt_cl",
        leaveCode = "CL",
        leaveTypeName = "Casual Leave",
        leavePolicyId = "pol_cl_2026",
        paid = paid,
        fromDate = fromDate,
        toDate = toDate,
        applicableLeaveDays = days,
        reason = reason,
        emergency = emergency,
        requestStatus = status.name,
        approvalModeSnapshot = mode.name,
        submittedByUid = submittedByUid,
        documentStatus = SupportingDocStatus.PENDING_STORAGE.name,
        validationStatus = "PENDING_BACKEND_VALIDATION",
    )

    @Test
    fun `leave type duplicate code lock and policy overlap validation work`() {
        val existingTypes = listOf(sampleType(id = "lt_1", code = "CL", name = "Casual Leave"))
        assertNotNull(
            LeaveManagementPolicy.validateLeaveType(
                LeaveTypeFormInput(name = "Duplicate CL", code = "cl", active = true),
                existingTypes,
            ),
        )
        // Updating same record allowed
        assertNull(
            LeaveManagementPolicy.validateLeaveType(
                LeaveTypeFormInput(id = "lt_1", name = "Casual Leave Updated", code = "CL", active = true),
                existingTypes,
                excludeId = "lt_1",
            ),
        )
        // Inactive type does not block new active code
        assertNull(
            LeaveManagementPolicy.validateLeaveType(
                LeaveTypeFormInput(name = "New CL", code = "CL", active = true),
                listOf(sampleType(id = "lt_old", code = "CL", active = false)),
            ),
        )

        val existingPolicies = listOf(samplePolicy(id = "p1", fromIso = "2026-01-01", toIso = "2026-12-31"))
        val overlap = LeaveManagementPolicy.validateLeavePolicy(
            LeavePolicyFormInput(
                leaveTypeId = "lt_cl",
                annualEntitlementDays = "12",
                effectiveFromIso = "2026-06-01",
                effectiveToIso = "2027-05-31",
                active = true,
            ),
            existingTypes.map { it.copy(id = "lt_cl") },
            existingPolicies,
        )
        assertNotNull(overlap)
        assertTrue(overlap!!.contains("Overlapping"))

        val nonOverlap = LeaveManagementPolicy.validateLeavePolicy(
            LeavePolicyFormInput(
                leaveTypeId = "lt_cl",
                annualEntitlementDays = "12",
                effectiveFromIso = "2027-01-01",
                effectiveToIso = "2027-12-31",
                active = true,
            ),
            existingTypes.map { it.copy(id = "lt_cl") },
            existingPolicies,
        )
        assertNull(nonOverlap)
    }

    @Test
    fun `accrual engine supports pro-rata, probation, leap year, carry forward, cap and idempotency`() {
        assertTrue(LeaveManagementPolicy.isLeapYear(2024))
        assertFalse(LeaveManagementPolicy.isLeapYear(2026))
        assertEquals(29, LeaveManagementPolicy.daysInMonth(2024, 2))
        assertEquals(28, LeaveManagementPolicy.daysInMonth(2026, 2))

        val finBounds = LeaveManagementPolicy.resolveLeaveYearBounds(
            "2026-02-15",
            LeaveHospitalConfig(leaveYearType = LeaveYearType.FINANCIAL_YEAR.name),
        )
        assertEquals("2025-26", finBounds.first)
        assertEquals("2025-04-01", finBounds.second)
        assertEquals("2026-03-31", finBounds.third)

        val policy = samplePolicy(annual = 12.0, freq = LeaveAccrualFrequency.MONTHLY, maxAccum = 10.0)
        val emp = sampleEmployee(joiningDateIso = "2026-01-01")
        // Standard monthly accrual = 12/12 = 1.0
        val fullMonth = LeaveManagementPolicy.calculateAccrualDays(
            policy, emp, "2026-04-01", "2026-04-30", null, isOnProbation = false, emptySet(), "2026-04",
        )
        assertEquals(1.0, fullMonth, 0.001)

        // Pro-rata mid-month joining (16..30 = 15 of 30 days = 0.5)
        val midMonthEmp = sampleEmployee(joiningDateIso = "2026-04-16")
        val proRata = LeaveManagementPolicy.calculateAccrualDays(
            policy, midMonthEmp, "2026-04-01", "2026-04-30", null, isOnProbation = false, emptySet(), "2026-04",
        )
        assertEquals(0.5, proRata, 0.01)

        // Probation ineligible returns 0
        val probBlocked = LeaveManagementPolicy.calculateAccrualDays(
            policy.copy(probationEligible = false), emp, "2026-04-01", "2026-04-30",
            null, isOnProbation = true, emptySet(), "2026-04",
        )
        assertEquals(0.0, probBlocked, 0.001)

        // Max accumulation cap limits headroom (available = 9.5, cap = 10.0 -> accrual = 0.5)
        val nearCapBucket = LeaveTypeBalanceBucket(
            leaveTypeId = "lt_cl", paid = true, openingBalance = 9.5,
        )
        val capped = LeaveManagementPolicy.calculateAccrualDays(
            policy, emp, "2026-04-01", "2026-04-30", nearCapBucket, isOnProbation = false, emptySet(), "2026-04",
        )
        assertEquals(0.5, capped, 0.001)

        // Duplicate accrual idempotency blocks second run for same period
        val key = LeaveManagementPolicy.accrualIdempotencyKey(policy.id, "2026-04", emp.id)
        val dupRun = LeaveManagementPolicy.calculateAccrualDays(
            policy, emp, "2026-04-01", "2026-04-30", null, isOnProbation = false, setOf(key), "2026-04",
        )
        assertEquals(0.0, dupRun, 0.001)

        // Carry forward + expiry
        val (carried, expired) = LeaveManagementPolicy.calculateCarryForwardAndExpiry(
            samplePolicy(carryForward = true, cfLimit = 6.0, expiry = true),
            closingAvailable = 9.0,
        )
        assertEquals(6.0, carried, 0.001)
        assertEquals(3.0, expired, 0.001)
    }

    @Test
    fun `balance formula excludes pending leave and handles unpaid type`() {
        val bal = sampleBalance(
            opening = 2.0,
            accrued = 6.0,
            carryForward = 1.0,
            adjustments = 0.5,
            used = 3.0,
            pending = 4.0,
            paid = true,
        )
        // 2 + 6 + 1 + 0.5 - 3 = 6.5 (pending 4.0 NOT deducted)
        assertEquals(6.5, bal.bucketFor("lt_cl")!!.computeAvailable(), 0.001)
        assertEquals(6.5, bal.totalAvailablePaid(), 0.001)
    }

    @Test
    fun `Phase 13 calendar calculation respects holidays, weekly offs, scopes and half days`() {
        // 2026-12-25 (Fri, holiday), 2026-12-26 (Sat, working), 2026-12-27 (Sun, weekly off), 2026-12-28 (Mon, working)
        val holidays = listOf(
            HolidayRecord(
                id = "h1", hospitalId = hospA, name = "Hospital Annual Day", dateIso = "2026-12-25",
                holidayType = HolidayType.HOSPITAL.name, scopeType = CalendarScopeType.HOSPITAL.name,
                status = CalendarEntityStatus.ACTIVE.name,
            ),
            HolidayRecord(
                id = "h_dept_other", hospitalId = hospA, name = "OPD Maintenance Day", dateIso = "2026-12-28",
                holidayType = HolidayType.HOSPITAL.name, scopeType = CalendarScopeType.DEPARTMENT.name,
                applicableDepartmentIds = listOf("dept_opd"),
                status = CalendarEntityStatus.ACTIVE.name,
            ),
        )
        val weeklyOffs = listOf(
            WeeklyOffPolicy(
                id = "wo1", hospitalId = hospA, name = "Sunday Off",
                scopeType = CalendarScopeType.HOSPITAL.name,
                weeklyOffDays = listOf(WeekdayOption.SUNDAY.name),
                effectiveFromIso = "2026-01-01",
                status = CalendarEntityStatus.ACTIVE.name,
            ),
        )

        val excludedCalc = LeaveManagementPolicy.calculateLeaveDays(
            fromDateIso = "2026-12-25", toDateIso = "2026-12-28",
            halfDayType = LeaveHalfDayType.FULL_DAY,
            policy = samplePolicy(includeHolidays = false, includeWeeklyOffs = false),
            employeeId = "emp_1", departmentId = "dept_icu",
            holidays = holidays, weeklyOffPolicies = weeklyOffs, rotations = emptyList(), weeklyOffExceptions = emptyList(),
        )
        assertNull(excludedCalc.error)
        assertEquals(4, excludedCalc.totalCalendarDays)
        // Dec 25 excluded (holiday), Dec 27 excluded (Sunday), Dec 28 OPD holiday doesn't apply to ICU -> 2.0 days
        assertEquals(2.0, excludedCalc.applicableLeaveDays, 0.001)

        val includedCalc = LeaveManagementPolicy.calculateLeaveDays(
            fromDateIso = "2026-12-25", toDateIso = "2026-12-28",
            halfDayType = LeaveHalfDayType.FULL_DAY,
            policy = samplePolicy(includeHolidays = true, includeWeeklyOffs = true),
            employeeId = "emp_1", departmentId = "dept_icu",
            holidays = holidays, weeklyOffPolicies = weeklyOffs, rotations = emptyList(), weeklyOffExceptions = emptyList(),
        )
        assertEquals(4.0, includedCalc.applicableLeaveDays, 0.001)

        val halfCalc = LeaveManagementPolicy.calculateLeaveDays(
            fromDateIso = "2026-12-28", toDateIso = "2026-12-28",
            halfDayType = LeaveHalfDayType.FIRST_HALF,
            policy = samplePolicy(halfDayAllowed = true),
            employeeId = "emp_1", departmentId = "dept_icu",
            holidays = holidays, weeklyOffPolicies = weeklyOffs, rotations = emptyList(), weeklyOffExceptions = emptyList(),
        )
        assertEquals(0.5, halfCalc.applicableLeaveDays, 0.001)
    }

    @Test
    fun `application validation enforces balance, overlap, notice, emergency post-facto, doc and isolation`() {
        val emp = sampleEmployee()
        val type = sampleType()
        val policy = samplePolicy(notice = 2, maxConsec = 3.0, backdated = false, emergency = true, postFactoWindow = 3, maxPending = 2)
        val okCalc = LeaveManagementPolicy.calculateLeaveDays(
            "2026-12-30", "2026-12-31", LeaveHalfDayType.FULL_DAY, policy, emp.id, emp.departmentId,
            emptyList(), emptyList(), emptyList(), emptyList(),
        )

        // Valid
        assertNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Personal urgent errand"),
                okCalc, sampleBalance(used = 3.0), emptyList(), "2026-12-27",
            ),
        )

        // Notice period blocked for non-emergency
        val shortNoticeCalc = LeaveManagementPolicy.calculateLeaveDays(
            "2026-12-28", "2026-12-28", LeaveHalfDayType.FULL_DAY, policy, emp.id, emp.departmentId,
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-28", "2026-12-28", reason = "Short notice test"),
                shortNoticeCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )

        // Post-facto emergency within 3-day window allowed; outside blocked
        val emergencyInCalc = LeaveManagementPolicy.calculateLeaveDays(
            "2026-12-25", "2026-12-25", LeaveHalfDayType.FULL_DAY, policy, emp.id, emp.departmentId,
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-25", "2026-12-25", reason = "Hospitalized family member", emergency = true),
                emergencyInCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )
        val emergencyLateCalc = LeaveManagementPolicy.calculateLeaveDays(
            "2026-12-20", "2026-12-20", LeaveHalfDayType.FULL_DAY, policy, emp.id, emp.departmentId,
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-20", "2026-12-20", reason = "Too late emergency", emergency = true),
                emergencyLateCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )

        // Duplicate overlapping pending request blocked
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Duplicate overlap test"),
                okCalc, sampleBalance(), listOf(sampleRequest(fromDate = "2026-12-29", toDate = "2026-12-30")), "2026-12-27",
            ),
        )

        // Insufficient balance blocked when allowNegativeBalance = false
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Low balance check"),
                okCalc, sampleBalance(opening = 1.0, accrued = 0.0, carryForward = 0.0, adjustments = 0.0, used = 0.0),
                emptyList(), "2026-12-27",
            ),
        )

        // Supporting document required check
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy.copy(supportingDocumentRequired = true),
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Medical certificate missing"),
                okCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )
        assertNull(
            LeaveManagementPolicy.validateLeaveApplication(
                emp, empUid, hospA, type, policy.copy(supportingDocumentRequired = true),
                LeaveApplicationFormInput(
                    "lt_cl", "2026-12-30", "2026-12-31", reason = "Medical certificate attached",
                    supportingDocument = SupportingDocumentMeta(
                        fileName = "rx.jpg", mimeType = "image/jpeg", fileSizeBytes = 1024L,
                        category = "SUPPORTING_PHOTO", storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
                    ),
                ),
                okCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )

        // Cross-hospital, wrong employee, inactive employee blocked
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                sampleEmployee(hospitalId = hospB), empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Cross hospital"),
                okCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                sampleEmployee(userId = "other_uid"), empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Other user"),
                okCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )
        assertNotNull(
            LeaveManagementPolicy.validateLeaveApplication(
                sampleEmployee(status = "RESIGNED", active = false), empUid, hospA, type, policy,
                LeaveApplicationFormInput("lt_cl", "2026-12-30", "2026-12-31", reason = "Inactive staff"),
                okCalc, sampleBalance(), emptyList(), "2026-12-27",
            ),
        )
    }

    @Test
    fun `workflows, SoD, 5 granular HR perms, roster conflict, markers, payroll hook and CSV safety work`() {
        // Granular HR permissions default to false & are strictly segregated
        assertFalse(LeaveManagementPolicy.canManagePolicies(UserRole.HR_MANAGER, hospA, hospA, HrPermissions(), true))
        assertTrue(LeaveManagementPolicy.canManagePolicies(UserRole.HR_MANAGER, hospA, hospA, HrPermissions(leavePolicyMgmt = true), true))
        assertFalse(LeaveManagementPolicy.canManageRequests(UserRole.HR_MANAGER, hospA, hospA, HrPermissions(leavePolicyMgmt = true), true))
        assertTrue(LeaveManagementPolicy.canManageBalances(UserRole.HR_MANAGER, hospA, hospA, HrPermissions(leaveBalanceMgmt = true), true))
        assertTrue(LeaveManagementPolicy.canProcessAccrual(UserRole.HR_MANAGER, hospA, hospA, HrPermissions(leaveAccrualMgmt = true), true))
        assertTrue(LeaveManagementPolicy.canViewReports(UserRole.HR_MANAGER, hospA, hospA, HrPermissions(leaveReportView = true), true))

        // Workflow & SoD
        assertEquals(LeaveRequestStatus.PENDING_ADMIN_APPROVAL, LeaveManagementPolicy.initialSubmittedStatus(LeaveApprovalMode.ADMIN_ONLY))
        assertEquals(LeaveRequestStatus.PENDING_HR_VERIFICATION, LeaveManagementPolicy.initialSubmittedStatus(LeaveApprovalMode.HR_THEN_ADMIN))
        assertEquals(LeaveRequestStatus.APPROVED, LeaveManagementPolicy.nextStatusOnHrAction(LeaveApprovalMode.HR_ONLY))
        val req = sampleRequest()
        assertNotNull(LeaveManagementPolicy.canAdminApprove(req, adminUid, UserRole.HOSPITAL_ADMIN, true))
        assertNotNull(LeaveManagementPolicy.canHrVerifyOrApprove(req.copy(submittedByUid = hrUid), hrUid, UserRole.HR_MANAGER, true, true))
        assertNull(LeaveManagementPolicy.canHrVerifyOrApprove(req, hrUid, UserRole.HR_MANAGER, true, true))
        assertNotNull(LeaveManagementPolicy.canReject(req, hrUid, UserRole.HR_MANAGER, true, "no"))
        assertNull(LeaveManagementPolicy.canReject(req, hrUid, UserRole.HR_MANAGER, true, "Ward shortage"))
        assertNull(LeaveManagementPolicy.canEmployeeCancel(req, empUid, true))
        assertNull(LeaveManagementPolicy.canRequestWithdrawal(req.copy(requestStatus = LeaveRequestStatus.APPROVED.name, fromDate = "2026-12-30"), empUid, "2026-12-27"))
        assertNotNull(LeaveManagementPolicy.canRequestWithdrawal(req.copy(requestStatus = LeaveRequestStatus.APPROVED.name, fromDate = "2026-12-25"), empUid, "2026-12-27"))

        // Phase 14/15 duty roster & shortage conflict detection
        val conflicts = LeaveManagementPolicy.detectRosterAndShortageConflicts(
            employeeId = "emp_1", departmentId = "dept_icu",
            fromDateIso = "2026-12-29", toDateIso = "2026-12-29",
            shiftAssignments = listOf(
                ShiftAssignment(
                    id = "sa_1", hospitalId = hospA, employeeId = "emp_1", departmentId = "dept_icu",
                    shiftId = "sh_morn", shiftName = "Morning", startDateIso = "2026-12-01", endDateIso = "2026-12-31",
                    status = "ACTIVE",
                ),
            ),
            rosterEntries = listOf(
                DutyRosterEntry(
                    id = "dre_1", hospitalId = hospA, rosterId = "rst_1", assignmentId = "sa_1",
                    employeeId = "emp_1", departmentId = "dept_icu", departmentName = "ICU",
                    shiftId = "sh_morn", shiftName = "Morning", dutyDateIso = "2026-12-29",
                    dutyStatus = DutyEntryStatus.SCHEDULED.name,
                ),
            ),
            staffingRequirements = listOf(
                StaffingRequirement(
                    id = "sr_1", hospitalId = hospA, departmentId = "dept_icu", shiftId = "sh_morn",
                    minimumRequiredStaff = 1, effectiveFromIso = "2026-12-01", effectiveToIso = "2026-12-31",
                    status = "ACTIVE",
                ),
            ),
        )
        assertEquals(1, conflicts.size)
        assertTrue(conflicts.first().causesShortage)

        // Phase 16/17 read-only attendance markers (only APPROVED/COMPLETED, never pending)
        val markers = LeaveManagementPolicy.buildAttendanceMarkers(
            listOf(
                sampleRequest(id = "p1", status = LeaveRequestStatus.PENDING_HR_VERIFICATION),
                sampleRequest(id = "a1", status = LeaveRequestStatus.APPROVED, fromDate = "2026-12-29", toDate = "2026-12-30"),
            ),
        )
        assertEquals(2, markers.size)
        assertTrue(markers.all { it.leaveRequestId == "a1" })

        // Finalized payroll detection
        val payrolls = listOf(
            PayrollRecord(id = "pay_lock", hospitalId = hospA, employeeId = "emp_1", periodMonth = "2026-12", status = PayrollStatus.LOCKED.name),
        )
        assertEquals("pay_lock", LeaveManagementPolicy.findFinalizedPayrollForLeave(payrolls, "emp_1", "2026-12-29")?.id)

        // KPI metrics, 9 reports & CSV formula-injection neutralization
        val reqList = listOf(
            sampleRequest(id = "r1", status = LeaveRequestStatus.APPROVED, fromDate = "2026-12-27", toDate = "2026-12-28", emergency = true, reason = "=HYPERLINK(\"http://bad\")"),
            sampleRequest(id = "r2", status = LeaveRequestStatus.PENDING_HR_VERIFICATION, paid = false),
            sampleRequest(id = "r3", status = LeaveRequestStatus.REJECTED),
        )
        val metrics = LeaveManagementPolicy.buildMetrics(reqList, "2026-12-27")
        assertEquals(1, metrics.onLeaveToday)
        assertEquals(1, metrics.pendingHrVerification)
        assertEquals(1, metrics.approvedThisMonth)
        assertEquals(1, metrics.rejectedRequests)
        assertEquals(1, metrics.emergencyRequests)
        assertEquals(1, metrics.unpaidRequests)

        val runs = listOf(LeaveAccrualRun(id = "run1", periodKey = "2026-12", employeesProcessed = 5, totalDaysAccrued = 5.0))
        LeaveReportType.entries.forEach { report ->
            val rows = LeaveManagementPolicy.buildReport(report, reqList, listOf(sampleBalance()), runs)
            assertTrue("Expected rows for $report", rows.isNotEmpty())
        }
        val csv = LeaveManagementPolicy.buildRequestsCsv(reqList)
        assertTrue(csv.contains("'=HYPERLINK"))
        assertTrue(csv.contains("PENDING_BACKEND_VALIDATION"))
        assertTrue(csv.contains("PENDING_STORAGE"))
    }

    @Test
    fun `employee leave screen shows PENDING_STORAGE, breakdown and switches tabs`() {
        var activeTab = LeaveEmployeeTab.APPLY
        val policy = samplePolicy()
        val type = sampleType()
        composeRule.setContent {
            MedStaffTheme {
                EmployeeLeaveScreen(
                    state = LeaveUiState(
                        employeeOnlyMode = true,
                        selfEmployee = sampleEmployee(),
                        leaveTypes = listOf(type),
                        leavePolicies = listOf(policy),
                        myBalance = sampleBalance(),
                        myRequests = listOf(sampleRequest(id = "emp_lr_1")),
                        employeeTab = activeTab,
                        appForm = LeaveApplicationFormInput(
                            leaveTypeId = type.id,
                            fromDate = "2026-12-29",
                            toDate = "2026-12-30",
                            reason = "Personal work",
                            supportingDocument = SupportingDocumentMeta(
                                fileName = "note.pdf",
                                mimeType = "application/pdf",
                                fileSizeBytes = 1024L,
                                storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
                            ),
                        ),
                    ),
                    onSelectTab = { activeTab = it },
                    onUpdateForm = {},
                    onSubmit = {},
                    onCancel = { _, _ -> },
                    onWithdraw = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("lv_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("lv_emp_apply_list").performScrollToNode(hasTestTag("lv_supporting_doc_card"))
        composeRule.onAllNodesWithText("PENDING_STORAGE", substring = true)[0].assertIsDisplayed()
        composeRule.onNodeWithTag("lv_emp_apply_list").performScrollToNode(hasTestTag("lv_day_breakdown_card"))
        composeRule.onNodeWithTag("lv_day_breakdown_card").assertIsDisplayed()
        composeRule.onNodeWithTag("lv_emp_tab_track").performClick()
        assertEquals(LeaveEmployeeTab.TRACK, activeTab)
    }

    @Test
    fun `admin leave dashboard renders KPIs, request queue and tabs`() {
        var tab = LeaveWorkspaceTab.REQUESTS
        composeRule.setContent {
            MedStaffTheme {
                AdminLeaveDashboardScreen(
                    state = LeaveUiState(
                        access = LeaveCallerAccess(
                            isAdmin = true,
                            role = UserRole.HOSPITAL_ADMIN,
                            canManagePolicies = true,
                            canManageRequests = true,
                            canManageBalances = true,
                            canProcessAccrual = true,
                            canViewReports = true,
                        ),
                        workspaceTab = tab,
                        leaveTypes = listOf(sampleType()),
                        leavePolicies = listOf(samplePolicy()),
                        allRequests = listOf(sampleRequest(id = "adm_lr_1")),
                    ),
                    isAdmin = true,
                    onSelectTab = { tab = it },
                    onUpdateFilter = {},
                    onSelectReportType = {},
                    onUpdateTypeForm = {},
                    onSaveType = {},
                    onUpdatePolicyForm = {},
                    onSavePolicy = {},
                    onAdjustBalance = { _, _, _, _, _ -> },
                    onRunAccrual = { _, _, _, _ -> },
                    onHrVerify = { _, _ -> },
                    onAdminApprove = { _, _ -> },
                    onReject = { _, _ -> },
                    onCancel = { _, _ -> },
                    onOpenHistory = {},
                    onDismissHistory = {},
                    onSaveConfig = {},
                    onExportCsv = {},
                    onDismissCsv = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("lv_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("lv_admin_req_adm_lr_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("lv_admin_tab_reports").performScrollTo().performClick()
        assertEquals(LeaveWorkspaceTab.REPORTS, tab)
    }
}
