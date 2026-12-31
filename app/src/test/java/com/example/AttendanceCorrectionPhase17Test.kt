package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.domain.usecase.AttendanceCorrectionPolicy
import com.example.models.AttendanceCorrectionConfig
import com.example.models.AttendanceCorrectionFormInput
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceCorrectionType
import com.example.models.CorrectionApprovalMode
import com.example.models.CorrectionEmployeeTab
import com.example.models.CorrectionReportType
import com.example.models.CorrectionWorkspaceTab
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HrPermissions
import com.example.models.PayrollRecord
import com.example.models.PayrollStatus
import com.example.models.SupportingDocStatus
import com.example.models.SupportingDocumentMeta
import com.example.models.UserRole
import com.example.presentation.attendance.AdminAttendanceCorrectionDashboardScreen
import com.example.presentation.attendance.CorrectionUiState
import com.example.presentation.attendance.EmployeeAttendanceCorrectionScreen
import com.example.repositories.CorrectionCallerAccess
import com.example.ui.theme.MedStaffTheme
import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AttendanceCorrectionPhase17Test {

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
        status: String = "ACTIVE",
        active: Boolean = true,
    ) = Employee(
        id = id,
        hospitalId = hospitalId,
        employeeCode = "EMP-001",
        fullName = "Dr. Asha Rao",
        employmentStatus = status,
        active = active,
    )

    private fun sampleAttendance(
        id: String = "att_1",
        hospitalId: String = hospA,
        employeeId: String = "emp_1",
        userId: String = empUid,
        dateIso: String = "2026-12-20",
        overnight: Boolean = false,
        checkInMs: Long? = AttendanceCorrectionPolicy.localDateAndTimeToEpochMs(dateIso, "09:00", "Asia/Kolkata"),
        checkOutMs: Long? = null,
    ) = GpsAttendanceRecord(
        id = id,
        hospitalId = hospitalId,
        employeeId = employeeId,
        userId = userId,
        employeeName = "Dr. Asha Rao",
        employeeCode = "EMP-001",
        departmentId = "dept_icu",
        departmentName = "ICU",
        attendanceDate = dateIso,
        attendanceDateIso = dateIso,
        shiftId = "shift_morn",
        shiftName = "Morning Shift",
        shiftOvernight = overnight,
        checkInTime = checkInMs?.let { Timestamp(Date(it)) },
        checkOutTime = checkOutMs?.let { Timestamp(Date(it)) },
        attendanceStatus = if (checkInMs != null && checkOutMs == null) "INCOMPLETE" else "PRESENT",
    )

    private fun sampleRequest(
        id: String = "acr_1",
        status: AttendanceCorrectionStatus = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
        type: AttendanceCorrectionType = AttendanceCorrectionType.MISSING_CHECK_OUT,
        mode: CorrectionApprovalMode = CorrectionApprovalMode.HR_THEN_ADMIN,
        employeeUserId: String = empUid,
        submittedByUid: String = empUid,
        attendanceId: String = "att_1",
        attendanceDate: String = "2026-12-20",
        departmentName: String = "ICU",
        reason: String = "Forgot to punch out after emergency case",
    ) = AttendanceCorrectionRequest(
        id = id,
        hospitalId = hospA,
        attendanceId = attendanceId,
        employeeId = "emp_1",
        employeeUserId = employeeUserId,
        employeeCode = "EMP-001",
        employeeName = "Dr. Asha Rao",
        departmentId = "dept_icu",
        departmentName = departmentName,
        attendanceDate = attendanceDate,
        correctionType = type.name,
        originalCheckIn = "09:00",
        requestedCheckIn = null,
        originalCheckOut = null,
        requestedCheckOut = "17:00",
        originalAttendanceStatus = "INCOMPLETE",
        requestedAttendanceStatus = "PRESENT",
        reason = reason,
        requestStatus = status.name,
        approvalModeSnapshot = mode.name,
        submittedByUid = submittedByUid,
        supportingDocumentStatus = SupportingDocStatus.PENDING_STORAGE.name,
        validationStatus = "PENDING_BACKEND_VALIDATION",
    )

    @Test
    fun `missing check in and missing check out validation works with overnight support`() {
        val emp = sampleEmployee()
        val cfg = AttendanceCorrectionConfig(allowFutureAttendanceDates = false)

        // Missing Check Out valid
        val okOut = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = AttendanceCorrectionFormInput(
                attendanceId = "att_1",
                attendanceDate = "2026-12-20",
                correctionType = AttendanceCorrectionType.MISSING_CHECK_OUT,
                requestedCheckOutTime = "17:30",
                reason = "Completed ward rounds before leaving",
            ),
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNull(okOut)

        // Missing Check In valid
        val okIn = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(checkInMs = null),
            input = AttendanceCorrectionFormInput(
                attendanceId = "att_1",
                attendanceDate = "2026-12-20",
                correctionType = AttendanceCorrectionType.MISSING_CHECK_IN,
                requestedCheckInTime = "08:45",
                reason = "Phone battery died at hospital gate",
            ),
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNull(okIn)

        // Invalid time range (non-overnight check out before check in)
        val badRange = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = AttendanceCorrectionFormInput(
                attendanceId = "att_1",
                attendanceDate = "2026-12-20",
                correctionType = AttendanceCorrectionType.MISSING_CHECK_OUT,
                requestedCheckOutTime = "08:00",
                reason = "Incorrect check out time test",
            ),
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNotNull(badRange)
        assertTrue(badRange!!.contains("Check Out"))

        // Overnight shift correction (22:00 -> 06:00 next day = 480 mins)
        val nightStart = AttendanceCorrectionPolicy.localDateAndTimeToEpochMs("2026-12-20", "22:00", "Asia/Kolkata")
        val okOvernight = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(overnight = true, checkInMs = nightStart),
            input = AttendanceCorrectionFormInput(
                attendanceId = "att_1",
                attendanceDate = "2026-12-20",
                correctionType = AttendanceCorrectionType.MISSING_CHECK_OUT,
                requestedCheckOutTime = "06:00",
                requestedOvernight = true,
                reason = "Night ICU duty ended at 06:00 next morning",
            ),
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNull(okOvernight)
        assertEquals(480, AttendanceCorrectionPolicy.calculateDurationMinutes("22:00", "06:00", overnight = true))
    }

    @Test
    fun `duplicate pending, future date, ownership, cross-hospital and inactive employee are blocked`() {
        val emp = sampleEmployee()
        val cfg = AttendanceCorrectionConfig(allowFutureAttendanceDates = false)
        val baseInput = AttendanceCorrectionFormInput(
            attendanceId = "att_1",
            attendanceDate = "2026-12-20",
            correctionType = AttendanceCorrectionType.MISSING_CHECK_OUT,
            requestedCheckOutTime = "17:00",
            reason = "Forgot evening punch out",
        )

        // Duplicate pending lock
        val dup = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = baseInput,
            existingRequests = listOf(sampleRequest(status = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION)),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNotNull(dup)
        assertTrue(dup!!.contains("already exists"))

        // Rejected request does not block re-submission
        val reSubmit = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = baseInput,
            existingRequests = listOf(sampleRequest(status = AttendanceCorrectionStatus.REJECTED)),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNull(reSubmit)

        // Future date blocked
        val future = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(dateIso = "2026-12-30"),
            input = baseInput.copy(attendanceDate = "2026-12-30"),
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNotNull(future)

        // Wrong attendance ownership
        val wrongOwner = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(employeeId = "emp_other", userId = "other_uid"),
            input = baseInput,
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNotNull(wrongOwner)

        // Cross-hospital blocked
        val crossHosp = AttendanceCorrectionPolicy.validateSubmission(
            employee = sampleEmployee(hospitalId = hospB),
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = baseInput,
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNotNull(crossHosp)

        // Inactive employee blocked
        val inactive = AttendanceCorrectionPolicy.validateSubmission(
            employee = sampleEmployee(status = "RESIGNED", active = false),
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = baseInput,
            existingRequests = emptyList(),
            config = cfg,
            todayIso = "2026-12-27",
        )
        assertNotNull(inactive)

        // Supporting document required policy enforced when configured
        val missingDoc = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = baseInput.copy(supportingDocument = null),
            existingRequests = emptyList(),
            config = cfg.copy(requireDocumentForMissingPunch = true),
            todayIso = "2026-12-27",
        )
        assertNotNull(missingDoc)
        val withDoc = AttendanceCorrectionPolicy.validateSubmission(
            employee = emp,
            callerUid = empUid,
            hospitalId = hospA,
            attendance = sampleAttendance(),
            input = baseInput.copy(
                supportingDocument = SupportingDocumentMeta(
                    fileName = "duty_slip.jpg",
                    mimeType = "image/jpeg",
                    fileSizeBytes = 2048L,
                    category = "OFFICIAL_PROOF",
                    storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
                ),
            ),
            existingRequests = emptyList(),
            config = cfg.copy(requireDocumentForMissingPunch = true),
            todayIso = "2026-12-27",
        )
        assertNull(withDoc)
    }

    @Test
    fun `approval workflows, separation of duties, HR permissions and rejection remarks enforced`() {
        // Initial status by workflow mode
        assertEquals(
            AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
            AttendanceCorrectionPolicy.initialSubmittedStatus(CorrectionApprovalMode.ADMIN_ONLY),
        )
        assertEquals(
            AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
            AttendanceCorrectionPolicy.initialSubmittedStatus(CorrectionApprovalMode.HR_THEN_ADMIN),
        )
        assertEquals(
            AttendanceCorrectionStatus.PENDING_HR_VERIFICATION,
            AttendanceCorrectionPolicy.initialSubmittedStatus(CorrectionApprovalMode.HR_ONLY),
        )

        // HR permission gate
        assertTrue(
            AttendanceCorrectionPolicy.canManageCorrections(
                UserRole.HOSPITAL_ADMIN, hospA, hospA,
            ),
        )
        assertTrue(
            AttendanceCorrectionPolicy.canManageCorrections(
                UserRole.HR_MANAGER, hospA, hospA,
                permissions = HrPermissions(attendanceMgmt = true),
                hrAccountActive = true,
            ),
        )
        assertTrue(
            !AttendanceCorrectionPolicy.canManageCorrections(
                UserRole.HR_MANAGER, hospA, hospA,
                permissions = HrPermissions(attendanceMgmt = false),
                hrAccountActive = true,
            ),
        )
        assertTrue(
            !AttendanceCorrectionPolicy.canManageCorrections(
                UserRole.EMPLOYEE, hospA, hospA,
            ),
        )

        // Next status transitions
        assertEquals(
            AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL,
            AttendanceCorrectionPolicy.nextStatusOnHrAction(CorrectionApprovalMode.HR_THEN_ADMIN),
        )
        assertEquals(
            AttendanceCorrectionStatus.APPROVED,
            AttendanceCorrectionPolicy.nextStatusOnHrAction(CorrectionApprovalMode.HR_ONLY),
        )

        // HR_THEN_ADMIN blocks Admin skipping HR verification
        val pendingHr = sampleRequest(status = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION)
        assertNotNull(
            AttendanceCorrectionPolicy.canAdminApprove(pendingHr, adminUid, UserRole.HOSPITAL_ADMIN, true),
        )

        // Self-approval and SoD blocked
        val selfReq = sampleRequest(employeeUserId = adminUid, submittedByUid = adminUid, status = AttendanceCorrectionStatus.PENDING_ADMIN_APPROVAL)
        assertNotNull(
            AttendanceCorrectionPolicy.canAdminApprove(selfReq, adminUid, UserRole.HOSPITAL_ADMIN, true),
        )
        val selfHrReq = sampleRequest(employeeUserId = hrUid, submittedByUid = hrUid)
        assertNotNull(
            AttendanceCorrectionPolicy.canHrVerifyOrApprove(selfHrReq, hrUid, UserRole.HR_MANAGER, true, true),
        )
        val submittedByHr = sampleRequest(employeeUserId = empUid, submittedByUid = hrUid)
        assertNotNull(
            AttendanceCorrectionPolicy.canHrVerifyOrApprove(submittedByHr, hrUid, UserRole.HR_MANAGER, true, true),
        )

        // Rejection requires mandatory remarks
        assertNotNull(
            AttendanceCorrectionPolicy.canReject(pendingHr, hrUid, UserRole.HR_MANAGER, true, "no"),
        )
        assertNull(
            AttendanceCorrectionPolicy.canReject(pendingHr, hrUid, UserRole.HR_MANAGER, true, "Shift log does not match"),
        )

        // Duplicate apply blocked once APPLIED; FAILED is retryable
        assertNull(AttendanceCorrectionPolicy.canApply(sampleRequest(status = AttendanceCorrectionStatus.APPROVED)))
        assertNull(AttendanceCorrectionPolicy.canApply(sampleRequest(status = AttendanceCorrectionStatus.FAILED)))
        assertNotNull(AttendanceCorrectionPolicy.canApply(sampleRequest(status = AttendanceCorrectionStatus.APPLIED)))
        assertNotNull(AttendanceCorrectionPolicy.canApply(sampleRequest(status = AttendanceCorrectionStatus.APPLYING)))
        assertTrue(!AttendanceCorrectionPolicy.isValidTransition(AttendanceCorrectionStatus.APPLIED, AttendanceCorrectionStatus.APPROVED))
        assertTrue(AttendanceCorrectionPolicy.isValidTransition(AttendanceCorrectionStatus.APPROVED, AttendanceCorrectionStatus.APPLYING))
        assertTrue(AttendanceCorrectionPolicy.isValidTransition(AttendanceCorrectionStatus.APPLYING, AttendanceCorrectionStatus.APPLIED))
        assertTrue(AttendanceCorrectionPolicy.isValidTransition(AttendanceCorrectionStatus.APPLYING, AttendanceCorrectionStatus.FAILED))
        assertTrue(AttendanceCorrectionPolicy.isValidTransition(AttendanceCorrectionStatus.FAILED, AttendanceCorrectionStatus.APPLYING))
    }

    @Test
    fun `finalized payroll detection, 6 reports and CSV injection neutralization work`() {
        val payrolls = listOf(
            PayrollRecord(id = "pay_draft", hospitalId = hospA, employeeId = "emp_1", periodMonth = "2026-11", status = PayrollStatus.DRAFT.name),
            PayrollRecord(id = "pay_paid", hospitalId = hospA, employeeId = "emp_1", periodMonth = "2026-10", status = PayrollStatus.PAID.name),
            PayrollRecord(id = "pay_locked", hospitalId = hospA, employeeId = "emp_1", periodMonth = "2026-09", status = PayrollStatus.LOCKED.name),
        )
        assertNull(AttendanceCorrectionPolicy.findFinalizedPayroll(payrolls, "emp_1", "2026-11-15"))
        assertEquals("pay_paid", AttendanceCorrectionPolicy.findFinalizedPayroll(payrolls, "emp_1", "2026-10-12")?.id)
        assertEquals("pay_locked", AttendanceCorrectionPolicy.findFinalizedPayroll(payrolls, "emp_1", "2026-09-04")?.id)

        val reqs = listOf(
            sampleRequest(id = "r1", status = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION, attendanceDate = "2026-12-10", reason = "=SUM(A1:A2)"),
            sampleRequest(id = "r2", status = AttendanceCorrectionStatus.APPLIED, attendanceDate = "2026-12-11"),
            sampleRequest(id = "r3", status = AttendanceCorrectionStatus.REJECTED, attendanceDate = "2026-11-12"),
        )
        val metrics = AttendanceCorrectionPolicy.buildMetrics(reqs)
        assertEquals(3, metrics.totalRequests)
        assertEquals(1, metrics.pendingHrVerification)
        assertEquals(1, metrics.applied)
        assertEquals(1, metrics.rejected)

        CorrectionReportType.entries.forEach { reportType ->
            val rows = AttendanceCorrectionPolicy.buildReport(reportType, reqs)
            assertTrue("Expected rows for $reportType", rows.isNotEmpty())
        }

        val csv = AttendanceCorrectionPolicy.buildCsv(reqs)
        assertTrue(csv.contains("\"'=SUM(A1:A2)\""))
        assertTrue(csv.contains("PENDING_BACKEND_VALIDATION"))
        assertTrue(csv.contains("PENDING_STORAGE"))
    }

    @Test
    fun `employee correction screen displays PENDING_STORAGE and allows tab switch`() {
        var selectedTab = CorrectionEmployeeTab.RAISE
        composeRule.setContent {
            MedStaffTheme {
                EmployeeAttendanceCorrectionScreen(
                    state = CorrectionUiState(
                        employeeOnlyMode = true,
                        myAttendanceRecords = listOf(sampleAttendance()),
                        myRequests = listOf(sampleRequest(id = "req_emp_1")),
                        employeeTab = selectedTab,
                    ),
                    onSelectTab = { selectedTab = it },
                    onSelectAttendance = {},
                    onUpdateForm = {},
                    onSubmit = {},
                    onCancel = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("acr_employee_screen").assertIsDisplayed()
        composeRule.onAllNodesWithText("PENDING_STORAGE", substring = true)[0].assertIsDisplayed()
        composeRule.onNodeWithTag("acr_pick_photo_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("acr_emp_tab_track").performClick()
        assertEquals(CorrectionEmployeeTab.TRACK, selectedTab)
    }

    @Test
    fun `admin correction dashboard renders metrics, workflow actions and reports tab`() {
        var activeTab = CorrectionWorkspaceTab.REQUESTS
        val req = sampleRequest(id = "req_adm_1", status = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION)
        composeRule.setContent {
            MedStaffTheme {
                AdminAttendanceCorrectionDashboardScreen(
                    state = CorrectionUiState(
                        access = CorrectionCallerAccess(
                            isAdmin = true,
                            canManageAttendance = true,
                            role = UserRole.HOSPITAL_ADMIN,
                        ),
                        workspaceTab = activeTab,
                        allRequests = listOf(req),
                    ),
                    isAdmin = true,
                    canManageAttendance = true,
                    onSelectTab = { activeTab = it },
                    onUpdateFilter = {},
                    onSelectReportType = {},
                    onHrVerify = { _, _ -> },
                    onAdminApprove = { _, _ -> },
                    onReject = { _, _ -> },
                    onApply = {},
                    onOpenHistory = {},
                    onDismissHistory = {},
                    onSaveConfig = {},
                    onExportCsv = {},
                    onDismissCsv = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("acr_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("acr_admin_req_req_adm_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("acr_admin_tab_reports").performScrollTo().performClick()
        assertEquals(CorrectionWorkspaceTab.REPORTS, activeTab)
    }
}
