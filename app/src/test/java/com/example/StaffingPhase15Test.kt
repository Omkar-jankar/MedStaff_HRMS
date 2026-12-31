package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.domain.usecase.StaffingPolicy
import com.example.models.DutyRosterEntry
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.HospitalStaffingConfig
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.LeaveAvailabilityStatus
import com.example.models.ReplacementApprovalMode
import com.example.models.ReplacementRequest
import com.example.models.ReplacementRequestStatus
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.ShortageAlertStatus
import com.example.models.ShortageSeverity
import com.example.models.StaffShortageAlert
import com.example.models.StaffingRequirement
import com.example.models.StaffingRequirementFormInput
import com.example.models.UserRole
import com.example.models.WeeklyOffPolicy
import com.example.presentation.staffing.EmployeeReplacementScreen
import com.example.presentation.staffing.StaffingUiState
import com.example.presentation.staffing.StaffingWorkspaceScreen
import com.example.repositories.StaffingCallerAccess
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StaffingPhase15Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleEmployee(
        id: String,
        hospitalId: String = "H1",
        deptId: String = "DEPT_ICU",
        desigId: String = "DESIG_NURSE",
        status: String = "ACTIVE",
        userId: String = "uid_$id",
    ) = Employee(
        id = id,
        employeeCode = "EMP-$id",
        hospitalId = hospitalId,
        fullName = "Staff $id",
        departmentId = deptId,
        designationId = desigId,
        employmentStatus = status,
        active = status == "ACTIVE",
        userId = userId,
    )

    private fun sampleShift(
        id: String = "SH_MORN",
        code: String = "MORN",
        start: String = "08:00",
        end: String = "16:00",
        overnight: Boolean = false,
    ) = ShiftDefinition(
        id = id,
        hospitalId = "H1",
        shiftCode = code,
        name = "Shift $code",
        startTimeLocal = start,
        endTimeLocal = end,
        overnight = overnight,
        active = true,
    )

    private fun sampleAssignment(
        id: String,
        empId: String,
        deptId: String = "DEPT_ICU",
        shiftId: String = "SH_MORN",
        dateIso: String = "2027-05-10",
        start: String = "08:00",
        end: String = "16:00",
        overnight: Boolean = false,
        status: String = "ACTIVE",
    ) = ShiftAssignment(
        id = id,
        hospitalId = "H1",
        employeeId = empId,
        employeeCode = "EMP-$empId",
        employeeName = "Staff $empId",
        employeeUserId = "uid_$empId",
        departmentId = deptId,
        shiftId = shiftId,
        shiftCode = if (shiftId == "SH_MORN") "MORN" else "NIGHT",
        startTimeLocal = start,
        endTimeLocal = end,
        overnight = overnight,
        startDateIso = dateIso,
        endDateIso = dateIso,
        status = status,
    )

    @Test
    fun hrPermissionsDefaultFalseAndGateCorrectly() {
        val defaults = HrPermissions()
        assertFalse(defaults.staffShortageMgmt)
        assertFalse(defaults.shiftReplacementMgmt)
        assertFalse(StaffingPolicy.canManageShortage(UserRole.HR_MANAGER, "H1", "H1", defaults, hrAccountActive = true))
        assertFalse(StaffingPolicy.canManageReplacements(UserRole.HR_MANAGER, "H1", "H1", defaults, hrAccountActive = true))

        val shortageOnly = defaults.withPermission(HrPermissionKey.STAFF_SHORTAGE_MGMT, true)
        assertTrue(StaffingPolicy.canManageShortage(UserRole.HR_MANAGER, "H1", "H1", shortageOnly, hrAccountActive = true))
        assertFalse(StaffingPolicy.canManageReplacements(UserRole.HR_MANAGER, "H1", "H1", shortageOnly, hrAccountActive = true))
        assertFalse(StaffingPolicy.canManageShortage(UserRole.HR_MANAGER, "H1", "H2", shortageOnly, hrAccountActive = true))

        val replOnly = defaults.withPermission(HrPermissionKey.SHIFT_REPLACEMENT_MGMT, true)
        assertTrue(StaffingPolicy.canManageReplacements(UserRole.HR_MANAGER, "H1", "H1", replOnly, hrAccountActive = true))
        assertFalse(StaffingPolicy.canManageShortage(UserRole.HR_MANAGER, "H1", "H1", replOnly, hrAccountActive = true))

        assertTrue(StaffingPolicy.canManageShortage(UserRole.HOSPITAL_ADMIN, "H1", "H1"))
        assertTrue(StaffingPolicy.canManageReplacements(UserRole.HOSPITAL_ADMIN, "H1", "H1"))
        assertFalse(StaffingPolicy.canManageShortage(UserRole.EMPLOYEE, "H1", "H1"))
        assertFalse(StaffingPolicy.canManageReplacements(UserRole.SUPER_ADMIN, null, "H1"))
    }

    @Test
    fun validateRequirementChecksHospitalDateRangeAndStaffCount() {
        assertFalse(
            StaffingPolicy.validateRequirement(
                StaffingRequirementFormInput(departmentId = "", shiftId = "S1", minimumRequiredStaff = 2, effectiveFromIso = "2027-05-01", effectiveToIso = "2027-05-31"),
            ).isValid,
        )
        assertFalse(
            StaffingPolicy.validateRequirement(
                StaffingRequirementFormInput(departmentId = "D1", shiftId = "S1", minimumRequiredStaff = 0, effectiveFromIso = "2027-05-01", effectiveToIso = "2027-05-31"),
            ).isValid,
        )
        assertFalse(
            StaffingPolicy.validateRequirement(
                StaffingRequirementFormInput(departmentId = "D1", shiftId = "S1", minimumRequiredStaff = 2, effectiveFromIso = "2027-05-10", effectiveToIso = "2027-05-05"),
            ).isValid,
        )
        assertFalse(
            StaffingPolicy.validateRequirement(
                StaffingRequirementFormInput(departmentId = "D_OTHER", shiftId = "S1", minimumRequiredStaff = 2, effectiveFromIso = "2027-05-01", effectiveToIso = "2027-05-10"),
                validDepartmentIds = setOf("D1"),
                validShiftIds = setOf("S1"),
            ).isValid,
        )
        assertTrue(
            StaffingPolicy.validateRequirement(
                StaffingRequirementFormInput(departmentId = "D1", shiftId = "S1", minimumRequiredStaff = 4, effectiveFromIso = "2027-05-01", effectiveToIso = "2027-05-31", priority = 5),
                validDepartmentIds = setOf("D1"),
                validShiftIds = setOf("S1"),
            ).isValid,
        )
    }

    @Test
    fun evaluateShortageExcludesInactiveDuplicatesAndOverlapsAndClassifiesSeverity() {
        val config = HospitalStaffingConfig(
            hospitalId = "H1",
            criticalShortagePercent = 50,
            highShortagePercent = 30,
            mediumShortagePercent = 15,
            lowShortagePercent = 1,
        )
        val req = StaffingRequirement(
            id = "REQ1",
            hospitalId = "H1",
            departmentId = "DEPT_ICU",
            departmentName = "ICU",
            shiftId = "SH_MORN",
            shiftCode = "MORN",
            shiftName = "Morning",
            minimumRequiredStaff = 4,
            effectiveFromIso = "2027-05-01",
            effectiveToIso = "2027-05-31",
            priority = 2,
        )
        val employees = listOf(
            sampleEmployee("E1"),
            sampleEmployee("E2", status = "INACTIVE"),
            sampleEmployee("E3"),
            sampleEmployee("E4", hospitalId = "H2"),
        )
        val assignments = listOf(
            sampleAssignment("A1", "E1"),
            sampleAssignment("A1_DUP", "E1"), // duplicate same employee must only count once
            sampleAssignment("A2", "E2"), // inactive employee excluded
            sampleAssignment("A3", "E3", status = "CANCELLED"), // cancelled excluded
            sampleAssignment("A4", "E4"), // cross-hospital excluded
        )
        val alert = StaffingPolicy.evaluateShortage("H1", req, "2027-05-10", employees, assignments, emptyList(), config, "2027-05-01")
        assertEquals(1, alert.assignedStaff)
        assertEquals(3, alert.shortageCount)
        assertEquals(ShortageSeverity.CRITICAL, alert.parsedSeverity())
        assertEquals(ShortageAlertStatus.OPEN, alert.parsedStatus())

        // Overlapping shift on E1 excludes E1 from eligible count
        val overlapAssign = assignments + listOf(
            sampleAssignment("A1_OVERLAP", "E1", shiftId = "SH_OTHER", start = "12:00", end = "20:00"),
        )
        val overlapAlert = StaffingPolicy.evaluateShortage("H1", req, "2027-05-10", employees, overlapAssign, emptyList(), config, "2027-05-01")
        assertEquals(0, overlapAlert.assignedStaff)
        assertEquals(4, overlapAlert.shortageCount)
        assertEquals(ShortageSeverity.CRITICAL, overlapAlert.parsedSeverity())

        // Published roster entry counts distinct staff alongside assignments
        val rosterEntries = listOf(
            DutyRosterEntry(
                id = "RE1",
                hospitalId = "H1",
                employeeId = "E3",
                departmentId = "DEPT_ICU",
                shiftId = "SH_MORN",
                dutyDateIso = "2027-05-10",
                dutyStatus = "SCHEDULED",
            ),
        )
        val withRoster = StaffingPolicy.evaluateShortage("H1", req, "2027-05-10", employees, listOf(sampleAssignment("A1", "E1")), rosterEntries, config, "2027-05-01")
        assertEquals(2, withRoster.assignedStaff)
        assertEquals(2, withRoster.shortageCount)
        assertEquals(ShortageSeverity.CRITICAL, withRoster.parsedSeverity())
    }

    @Test
    fun evaluateReplacementCandidateFlagsConflictsAndReportsNotVerifiedLeave() {
        val shift = sampleShift("SH_MORN", "MORN", "08:00", "16:00", overnight = false)
        val orig = sampleEmployee("E1")
        val freeCand = sampleEmployee("E2")
        val busyCand = sampleEmployee("E3")
        val inactiveCand = sampleEmployee("E4", status = "INACTIVE")
        val otherDeptCand = sampleEmployee("E5", deptId = "DEPT_OPD")
        val holiday = HolidayRecord(
            id = "HOL1",
            hospitalId = "H1",
            name = "Hospital Day",
            dateIso = "2027-05-10",
            status = "ACTIVE",
        )
        val weeklyOff = WeeklyOffPolicy(
            id = "WO1",
            hospitalId = "H1",
            name = "Hospital Monday Off",
            scopeType = "HOSPITAL",
            weeklyOffDays = listOf("MONDAY"),
            effectiveFromIso = "2027-01-01",
            status = "ACTIVE",
        )

        val selfEval = StaffingPolicy.evaluateReplacementCandidate(
            "H1", orig, orig.id, "DEPT_ICU", null, shift, "2027-05-10",
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertFalse(selfEval.eligible)

        val inactiveEval = StaffingPolicy.evaluateReplacementCandidate(
            "H1", inactiveCand, orig.id, "DEPT_ICU", null, shift, "2027-05-10",
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertFalse(inactiveEval.eligible)

        val deptEval = StaffingPolicy.evaluateReplacementCandidate(
            "H1", otherDeptCand, orig.id, "DEPT_ICU", null, shift, "2027-05-10",
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertFalse(deptEval.eligible)

        val busyEval = StaffingPolicy.evaluateReplacementCandidate(
            "H1", busyCand, orig.id, "DEPT_ICU", null, shift, "2027-05-10",
            listOf(sampleAssignment("AB", "E3")), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertFalse(busyEval.eligible)

        val availWithHoliday = StaffingPolicy.evaluateReplacementCandidate(
            "H1", freeCand, orig.id, "DEPT_ICU", null, shift, "2027-05-10",
            emptyList(), emptyList(), listOf(holiday), listOf(weeklyOff), emptyList(), emptyList(),
        )
        assertTrue(availWithHoliday.eligible)
        assertNotNull(availWithHoliday.conflictWarning)
        assertEquals(LeaveAvailabilityStatus.NOT_VERIFIED, availWithHoliday.leaveAvailability)

        val cleanAvail = StaffingPolicy.evaluateReplacementCandidate(
            "H1", freeCand, orig.id, "DEPT_ICU", null, shift, "2027-05-11",
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        )
        assertTrue(cleanAvail.eligible)
        assertNull(cleanAvail.conflictWarning)
        assertEquals(LeaveAvailabilityStatus.NOT_VERIFIED, cleanAvail.leaveAvailability)
    }

    @Test
    fun approvalWorkflowEnforcesModesAndSeparationOfDuties() {
        val pending = ReplacementRequest(
            id = "R1",
            hospitalId = "H1",
            requestedByUid = "hr_uid_1",
            status = ReplacementRequestStatus.PENDING.name,
        )
        val sodAdminOnly = HospitalStaffingConfig(approvalMode = ReplacementApprovalMode.ADMIN_ONLY.name, requireSeparationOfDuties = true)
        assertFalse(StaffingPolicy.canApproveStep(pending, "hr_uid_2", UserRole.HR_MANAGER, true, sodAdminOnly).isValid)
        assertTrue(StaffingPolicy.canApproveStep(pending, "admin_uid", UserRole.HOSPITAL_ADMIN, true, sodAdminOnly).isValid)

        val hrThenAdmin = HospitalStaffingConfig(approvalMode = ReplacementApprovalMode.HR_THEN_ADMIN.name, requireSeparationOfDuties = true)
        // Requester cannot self-approve
        assertFalse(StaffingPolicy.canApproveStep(pending, "hr_uid_1", UserRole.HR_MANAGER, true, hrThenAdmin).isValid)
        // Another HR advances PENDING -> HR_APPROVED
        assertTrue(StaffingPolicy.canApproveStep(pending, "hr_uid_2", UserRole.HR_MANAGER, true, hrThenAdmin).isValid)
        assertEquals(
            ReplacementRequestStatus.HR_APPROVED,
            StaffingPolicy.nextStatusOnApproval(ReplacementRequestStatus.PENDING, UserRole.HR_MANAGER, hrThenAdmin),
        )
        // HR cannot give final approval on HR_APPROVED; Admin can
        val hrApproved = pending.copy(status = ReplacementRequestStatus.HR_APPROVED.name)
        assertFalse(StaffingPolicy.canApproveStep(hrApproved, "hr_uid_2", UserRole.HR_MANAGER, true, hrThenAdmin).isValid)
        assertTrue(StaffingPolicy.canApproveStep(hrApproved, "admin_uid", UserRole.HOSPITAL_ADMIN, true, hrThenAdmin).isValid)
        assertEquals(
            ReplacementRequestStatus.APPROVED,
            StaffingPolicy.nextStatusOnApproval(ReplacementRequestStatus.HR_APPROVED, UserRole.HOSPITAL_ADMIN, hrThenAdmin),
        )
        // Duplicate approval blocked
        val approved = pending.copy(status = ReplacementRequestStatus.APPROVED.name)
        assertFalse(StaffingPolicy.canApproveStep(approved, "admin_uid", UserRole.HOSPITAL_ADMIN, true, hrThenAdmin).isValid)

        // HR_ONLY allows authorized HR (non-requester)
        val hrOnly = HospitalStaffingConfig(approvalMode = ReplacementApprovalMode.HR_ONLY.name, requireSeparationOfDuties = true)
        assertTrue(StaffingPolicy.canApproveStep(pending, "hr_uid_2", UserRole.HR_MANAGER, true, hrOnly).isValid)
        assertFalse(StaffingPolicy.canApproveStep(pending, "hr_uid_1", UserRole.HR_MANAGER, true, hrOnly).isValid)
    }

    @Test
    fun managerWorkspaceDisplaysAlertsAndLeaveNotVerified() {
        val alert = StaffShortageAlert(
            id = "ALT1",
            hospitalId = "H1",
            departmentId = "DEPT_ICU",
            departmentName = "ICU",
            shiftId = "SH_MORN",
            shiftCode = "MORN",
            shiftName = "Morning",
            dutyDateIso = "2027-05-10",
            requiredStaff = 4,
            assignedStaff = 2,
            shortageCount = 2,
            severity = ShortageSeverity.CRITICAL.name,
            status = ShortageAlertStatus.OPEN.name,
        )
        val state = StaffingUiState(
            hospitalId = "H1",
            access = StaffingCallerAccess(uid = "admin", role = UserRole.HOSPITAL_ADMIN, isAdmin = true, canManageShortage = true, canManageReplacements = true),
            alerts = listOf(alert),
            filteredAlerts = listOf(alert),
            dashboardSummary = StaffingPolicy.summarizeDashboard(listOf(alert), emptyList()),
        )
        composeRule.setContent {
            MedStaffTheme {
                StaffingWorkspaceScreen(
                    state = state,
                    canManageShortage = true,
                    canManageReplacements = true,
                    isAdmin = true,
                    onTabSelected = {},
                    onRunDetection = {},
                    onUpdateFilter = { _, _, _, _, _ -> },
                    onClearFilters = {},
                    onCreateRequirement = {},
                    onEditRequirement = {},
                    onToggleRequirementStatus = { _, _ -> },
                    onOpenReplacementForm = {},
                    onApproveRequest = { _, _ -> },
                    onRejectRequest = { _, _ -> },
                    onCancelRequest = { _, _ -> },
                    onExecuteReplacement = {},
                    onOpenHistory = {},
                    onDismissHistory = {},
                    onSaveConfig = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("stf_alert_card_ALT1").assertIsDisplayed()
        composeRule.onNodeWithTag("stf_alert_replace_ALT1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Leave availability: NOT_VERIFIED", substring = true).assertIsDisplayed()
    }

    @Test
    fun employeeReplacementScreenIsStrictlyReadOnly() {
        val req = ReplacementRequest(
            id = "RPL1",
            hospitalId = "H1",
            originalEmployeeId = "E1",
            originalEmployeeName = "Staff One",
            originalEmployeeUserId = "uid_e1",
            replacementEmployeeId = "E2",
            replacementEmployeeName = "Staff Two",
            replacementEmployeeUserId = "uid_e2",
            shiftCode = "MORN",
            shiftName = "Morning",
            dutyDateIso = "2027-05-10",
            replacementReason = "Emergency coverage",
            status = ReplacementRequestStatus.COMPLETED.name,
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeReplacementScreen(
                    requests = listOf(req),
                    selfEmployeeId = "E2",
                    selfUserId = "uid_e2",
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("stf_emp_rpl_RPL1").assertIsDisplayed()
        composeRule.onNodeWithText("Replacement Duty Assigned").assertIsDisplayed()
        composeRule.onNodeWithText("Approve").assertDoesNotExist()
        composeRule.onNodeWithText("Reject").assertDoesNotExist()
        composeRule.onNodeWithText("Execute").assertDoesNotExist()
        composeRule.onNodeWithText("Cancel").assertDoesNotExist()
        composeRule.onNodeWithText("Request Replacement").assertDoesNotExist()
    }
}
