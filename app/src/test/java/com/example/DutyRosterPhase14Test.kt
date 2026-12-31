package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.domain.usecase.DutyRosterPolicy
import com.example.models.CalendarScopeType
import com.example.models.ConflictReviewDecision
import com.example.models.Department
import com.example.models.DutyConflictType
import com.example.models.DutyEntryStatus
import com.example.models.DutyRoster
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterFormInput
import com.example.models.DutyRosterStatus
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.HrPermissions
import com.example.models.LeaveAvailabilityStatus
import com.example.models.RotationCycleType
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.presentation.rosters.DutyRosterUiState
import com.example.presentation.rosters.DutyRosterWorkspaceScreen
import com.example.presentation.rosters.EmployeeDutyRosterScreen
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
class DutyRosterPhase14Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val hospId = "hosp_alpha"

    private fun sampleRoster(
        id: String = "rst_1",
        status: String = DutyRosterStatus.DRAFT.name,
        deptId: String? = "dept_icu",
        month: Int = 5,
        year: Int = 2027,
    ) = DutyRoster(
        id = id,
        hospitalId = hospId,
        departmentId = deptId,
        departmentName = "ICU",
        rosterMonth = month,
        rosterYear = year,
        name = "ICU May 2027",
        status = status,
        revision = 1,
    )

    private fun sampleEmployee(
        id: String = "emp_1",
        deptId: String = "dept_icu",
        status: String = "ACTIVE",
        hospital: String = hospId,
    ) = Employee(
        id = id,
        hospitalId = hospital,
        userId = "uid_$id",
        employeeCode = "EMP-001",
        fullName = "Staff Member",
        departmentId = deptId,
        designationId = "desig_1",
        employmentStatus = status,
        active = status == "ACTIVE",
    )

    private fun sampleShift(
        id: String = "shf_1",
        code: String = "MOR-1",
        start: String = "08:00",
        end: String = "16:00",
        overnight: Boolean = false,
        active: Boolean = true,
    ) = ShiftDefinition(
        id = id,
        hospitalId = hospId,
        name = "Morning Shift",
        shiftCode = code,
        startTimeLocal = start,
        endTimeLocal = end,
        overnight = overnight,
        active = active,
    )

    @Test
    fun rosterValidationPreventsDuplicateDepartmentMonthRosters() {
        val existing = listOf(sampleRoster(status = DutyRosterStatus.PUBLISHED.name))
        val dup = DutyRosterPolicy.validateRosterForm(
            input = DutyRosterFormInput(name = "ICU May Copy", departmentId = "dept_icu", rosterMonth = 5, rosterYear = 2027),
            existingRosters = existing,
        )
        assertFalse(dup.isValid)

        // Archived roster does not block creating a new roster for the same dept/month.
        val afterArchive = DutyRosterPolicy.validateRosterForm(
            input = DutyRosterFormInput(name = "ICU May New", departmentId = "dept_icu", rosterMonth = 5, rosterYear = 2027),
            existingRosters = listOf(sampleRoster(status = DutyRosterStatus.ARCHIVED.name)),
        )
        assertTrue(afterArchive.isValid)
    }

    @Test
    fun lockKeyIsDeterministicPerDepartmentAndPeriod() {
        assertEquals("dept_icu_2027_05", DutyRosterPolicy.rosterLockKey("dept_icu", 2027, 5))
        assertEquals("ALL_2027_05", DutyRosterPolicy.rosterLockKey(null, 2027, 5))
    }

    @Test
    fun rbacReusesShiftRosterMgmtPermissionWithoutAutoGrant() {
        assertTrue(DutyRosterPolicy.canManageRosters(UserRole.HOSPITAL_ADMIN, hospId, hospId))
        assertFalse(DutyRosterPolicy.canManageRosters(UserRole.HR_MANAGER, hospId, hospId, HrPermissions(), hrAccountActive = true))
        assertTrue(
            DutyRosterPolicy.canManageRosters(
                UserRole.HR_MANAGER, hospId, hospId,
                HrPermissions(shiftRosterMgmt = true), hrAccountActive = true,
            ),
        )
        assertFalse(DutyRosterPolicy.canManageRosters(UserRole.HR_MANAGER, "hosp_other", hospId, HrPermissions(shiftRosterMgmt = true), hrAccountActive = true))
        assertFalse(DutyRosterPolicy.canManageRosters(UserRole.EMPLOYEE, hospId, hospId))
    }

    @Test
    fun candidateValidationRejectsDuplicatesInactiveAndCrossHospital() {
        val roster = sampleRoster()
        val emp = sampleEmployee()
        val shift = sampleShift()
        val existing = listOf(
            ShiftAssignment(
                id = "asg_1", hospitalId = hospId, employeeId = emp.id,
                shiftId = shift.id, shiftCode = "MOR-1", startTimeLocal = "08:00", endTimeLocal = "16:00",
                startDateIso = "2027-05-03", endDateIso = "2027-05-03", status = "ACTIVE",
            ),
        )
        assertNotNull(DutyRosterPolicy.validateSingleCandidate(hospId, roster, emp, shift, "2027-05-03", existing))
        assertNull(DutyRosterPolicy.validateSingleCandidate(hospId, roster, emp, shift, "2027-05-04", existing))
        assertNotNull(DutyRosterPolicy.validateSingleCandidate(hospId, roster, sampleEmployee(status = "INACTIVE"), shift, "2027-05-04", emptyList()))
        assertNotNull(DutyRosterPolicy.validateSingleCandidate(hospId, roster, sampleEmployee(hospital = "hosp_b"), shift, "2027-05-04", emptyList()))
        assertNotNull(DutyRosterPolicy.validateSingleCandidate(hospId, roster, emp, sampleShift(active = false), "2027-05-04", emptyList()))
        assertNotNull(DutyRosterPolicy.validateSingleCandidate(hospId, roster, emp, shift, "2027-06-01", emptyList()))
    }

    @Test
    fun overnightShiftOverlapDetectedAcrossMidnight() {
        assertTrue(
            DutyRosterPolicy.doShiftsOverlapOnDates(
                dateA = "2027-05-04", startA = "06:00", endA = "14:00", overnightA = false,
                dateB = "2027-05-03", startB = "22:00", endB = "07:00", overnightB = true,
            ),
        )
        assertFalse(
            DutyRosterPolicy.doShiftsOverlapOnDates(
                dateA = "2027-05-04", startA = "08:00", endA = "16:00", overnightA = false,
                dateB = "2027-05-03", startB = "22:00", endB = "06:00", overnightB = true,
            ),
        )
    }

    @Test
    fun calendarConflictDetectsHolidaysWeeklyOffRotationsAndExceptions() {
        val hol = HolidayRecord(
            id = "h1", hospitalId = hospId, name = "Annual Day", dateIso = "2027-05-03",
            holidayType = HolidayType.HOSPITAL.name, scopeType = CalendarScopeType.DEPARTMENT.name,
            applicableDepartmentIds = listOf("dept_icu"),
        )
        val pol = WeeklyOffPolicy(
            id = "p1", hospitalId = hospId, name = "Standard",
            scopeType = CalendarScopeType.HOSPITAL.name,
            weeklyOffDays = listOf(WeekdayOption.TUESDAY.name),
            effectiveFromIso = "2027-01-01",
        )
        val rot = RotationPattern(
            id = "r1", hospitalId = hospId, name = "Biweekly",
            cycleType = RotationCycleType.EVERY_TWO_WEEKS.name,
            slotOffDaysCsv = listOf("WEDNESDAY", "THURSDAY"),
            scopeType = CalendarScopeType.DEPARTMENT.name,
            applicableDepartmentIds = listOf("dept_icu"),
            effectiveFromIso = "2027-05-03", // Monday
        )
        val exc = WeeklyOffException(
            id = "x1", hospitalId = hospId, employeeId = "emp_1",
            effectiveDateIso = "2027-05-05", // Wednesday
            originalWeeklyOffDays = listOf("WEDNESDAY"),
            revisedWeeklyOffDays = listOf("FRIDAY"),
            reason = "Swap",
        )

        // Holiday match (2027-05-03 Monday)
        val cHol = DutyRosterPolicy.evaluateCalendarConflict("emp_1", "dept_icu", "2027-05-03", listOf(hol), listOf(pol), emptyList(), emptyList())
        assertEquals(DutyConflictType.HOSPITAL_HOLIDAY, cHol.type)

        // Rotation weekly-off match (2027-05-05 Wednesday in slot 0)
        val cRot = DutyRosterPolicy.evaluateCalendarConflict("emp_1", "dept_icu", "2027-05-05", emptyList(), listOf(pol), listOf(rot), emptyList())
        assertEquals(DutyConflictType.WEEKLY_OFF, cRot.type)

        // Exception overrides rotation off on 2027-05-05 to Friday
        val cExc = DutyRosterPolicy.evaluateCalendarConflict("emp_1", "dept_icu", "2027-05-05", emptyList(), listOf(pol), listOf(rot), listOf(exc))
        assertEquals(DutyConflictType.NONE, cExc.type)
    }

    @Test
    fun bulkPreviewFlagsLeaveAsNotVerifiedAndValidatesPerEmployee() {
        val roster = sampleRoster()
        val emp1 = sampleEmployee(id = "emp_1")
        val emp2 = sampleEmployee(id = "emp_2", status = "INACTIVE")
        val preview = DutyRosterPolicy.buildBulkPreview(
            hospitalId = hospId,
            roster = roster,
            employees = listOf(emp1, emp2),
            departmentsById = mapOf("dept_icu" to Department(id = "dept_icu", hospitalId = hospId, name = "ICU", active = true)),
            shift = sampleShift(),
            dates = listOf("2027-05-03"),
            existingAssignments = emptyList(),
            holidays = emptyList(),
            policies = emptyList(),
            rotations = emptyList(),
            exceptions = emptyList(),
        )
        assertEquals(2, preview.size)
        assertTrue(preview[0].valid)
        assertEquals(LeaveAvailabilityStatus.NOT_VERIFIED, preview[0].leaveAvailability)
        assertFalse(preview[1].valid)
    }

    @Test
    fun publishReadinessBlocksPendingConflictsAndMissingPhase12Refs() {
        val roster = sampleRoster()
        val entryPending = DutyRosterEntry(
            id = "e1", hospitalId = hospId, rosterId = roster.id, assignmentId = "asg_1",
            employeeId = "emp_1", dutyDateIso = "2027-05-03", dutyStatus = DutyEntryStatus.SCHEDULED.name,
            conflictType = DutyConflictType.WEEKLY_OFF.name,
            conflictReviewDecision = ConflictReviewDecision.PENDING_REVIEW.name,
        )
        assertFalse(DutyRosterPolicy.evaluatePublishReadiness(roster, listOf(entryPending), setOf("asg_1")).canPublish)

        val entryApproved = entryPending.copy(conflictReviewDecision = ConflictReviewDecision.APPROVED_EXCEPTION.name)
        assertTrue(DutyRosterPolicy.evaluatePublishReadiness(roster, listOf(entryApproved), setOf("asg_1")).canPublish)
        assertFalse(DutyRosterPolicy.evaluatePublishReadiness(roster, listOf(entryApproved), setOf("other")).canPublish)
    }

    @Test
    fun workspaceScreenRendersManagerControlsAndTabs() {
        val roster = sampleRoster()
        composeRule.setContent {
            MedStaffTheme {
                DutyRosterWorkspaceScreen(
                    state = DutyRosterUiState(
                        hospitalId = hospId,
                        canManage = true,
                        rosters = listOf(roster),
                        selectedRosterId = roster.id,
                        filter = com.example.models.DutyRosterFilter(month = 5, year = 2027),
                    ),
                    canManage = true,
                    onTabSelected = {}, onCalendarModeSelected = {}, onRosterSelected = {},
                    onFilterChanged = {}, onShiftMonth = {}, onCreateRoster = {},
                    onEditRoster = {}, onScheduleEntry = { _, _ -> }, onBulkSchedule = {},
                    onReviewConflicts = {}, onPreviewPublish = {}, onReviseRoster = { _, _ -> },
                    onArchiveRoster = { _, _ -> }, onCancelEntry = { _, _, _ -> },
                    onOpenHistory = {}, onDismissHistory = {}, onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("dr_tab_ROSTERS").assertIsDisplayed()
        composeRule.onNodeWithTag("dr_tab_CALENDAR").assertIsDisplayed()
        composeRule.onNodeWithTag("dr_create_roster_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dr_publish_btn_rst_1").assertIsDisplayed()
    }

    @Test
    fun employeeDutyRosterScreenIsStrictlyReadOnly() {
        val entry = DutyRosterEntry(
            id = "dre_1", hospitalId = hospId, rosterId = "rst_1", assignmentId = "asg_1",
            employeeId = "emp_1", shiftCode = "MOR-1", shiftName = "Morning Shift",
            dutyDateIso = "2027-05-03", startTimeLocal = "08:00", endTimeLocal = "16:00",
            leaveAvailability = LeaveAvailabilityStatus.NOT_VERIFIED,
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeDutyRosterScreen(
                    summary = DutyRosterPolicy.buildEmployeeSummary(
                        publishedRosters = listOf(sampleRoster(status = DutyRosterStatus.PUBLISHED.name)),
                        publishedEntries = listOf(entry),
                        todayIso = "2027-05-03",
                    ),
                    holidays = emptyList(),
                    todayIso = "2027-05-03",
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("dr_emp_tab_0").assertIsDisplayed()
        composeRule.onNodeWithTag("dr_emp_entry_dre_1").assertIsDisplayed()
        composeRule.onNodeWithTag("dr_create_roster_button").assertDoesNotExist()
        composeRule.onNodeWithTag("dr_publish_btn_rst_1").assertDoesNotExist()
    }
}
