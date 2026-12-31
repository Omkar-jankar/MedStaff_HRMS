package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.models.BulkAssignmentItemResult
import com.example.models.BulkAssignmentResult
import com.example.models.Department
import com.example.models.Employee
import com.example.models.EmploymentStatus
import com.example.models.HrPermissions
import com.example.models.PlatformAuditEventType
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFilter
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentStatus
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftCalendarViewMode
import com.example.models.ShiftDefinition
import com.example.models.ShiftScheduleGrouping
import com.example.models.UserRole
import com.example.presentation.shiftassignments.EmployeeShiftScheduleScreen
import com.example.presentation.shiftassignments.ShiftAssignmentWorkspaceScreen
import com.example.presentation.shiftassignments.ShiftCalendarScreen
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
class ShiftAssignmentPhase12Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val hospId = "hosp_a"

    private val activeEmployee = Employee(
        id = "emp_1",
        hospitalId = hospId,
        userId = "uid_emp_1",
        employeeCode = "EMP-001",
        fullName = "Asha Deshmukh",
        departmentId = "dept_icu",
        employmentStatus = EmploymentStatus.ACTIVE.name,
        active = true,
    )

    private val inactiveEmployee = activeEmployee.copy(
        id = "emp_inactive",
        employeeCode = "EMP-002",
        active = false,
        employmentStatus = EmploymentStatus.RESIGNED.name,
    )

    private val otherHospitalEmployee = activeEmployee.copy(
        id = "emp_other",
        hospitalId = "hosp_b",
    )

    private val activeNightShift = ShiftDefinition(
        id = "shf_ngt",
        hospitalId = hospId,
        name = "Night ICU",
        shiftCode = "NGT-ICU",
        shiftType = "NIGHT",
        departmentId = "dept_icu",
        departmentName = "ICU",
        startTimeLocal = "22:00",
        endTimeLocal = "06:00",
        hospitalTimezone = "Asia/Kolkata",
        overnight = true,
        grossDurationMinutes = 480,
        breakDurationMinutes = 30,
        paidBreakMinutes = 0,
        unpaidBreakMinutes = 30,
        netWorkingMinutes = 450,
        active = true,
    )

    private val activeDayShift = activeNightShift.copy(
        id = "shf_day",
        name = "Morning Ward",
        shiftCode = "MRN-WRD",
        shiftType = "MORNING",
        startTimeLocal = "08:00",
        endTimeLocal = "16:00",
        overnight = false,
    )

    private val inactiveShift = activeDayShift.copy(id = "shf_off", shiftCode = "OLD", active = false)
    private val otherHospitalShift = activeDayShift.copy(id = "shf_b", hospitalId = "hosp_b")

    private fun sampleAssignment(
        id: String = "sha_1",
        employeeId: String = "emp_1",
        shiftId: String = "shf_ngt",
        shiftCode: String = "NGT-ICU",
        start: String = "2027-01-05",
        end: String = "2027-01-11",
        overnight: Boolean = true,
        status: String = ShiftAssignmentStatus.ACTIVE.name,
    ) = ShiftAssignment(
        id = id,
        hospitalId = hospId,
        employeeId = employeeId,
        employeeCode = "EMP-001",
        employeeName = "Asha Deshmukh",
        employeeUserId = "uid_emp_1",
        departmentId = "dept_icu",
        departmentName = "ICU",
        shiftId = shiftId,
        shiftName = if (overnight) "Night ICU" else "Morning Ward",
        shiftCode = shiftCode,
        startTimeLocal = if (overnight) "22:00" else "08:00",
        endTimeLocal = if (overnight) "06:00" else "16:00",
        overnight = overnight,
        startDateIso = start,
        endDateIso = end,
        assignmentType = ShiftAssignmentType.WEEKLY.name,
        status = status,
    )

    @Test
    fun dailyWeeklyMonthlyAndFutureDateValidationSucceeds() {
        val daily = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeDayShift.id,
                startDateIso = "2027-02-10",
                endDateIso = "",
                assignmentType = ShiftAssignmentType.DAILY,
            ),
            employee = activeEmployee,
            shift = activeDayShift,
            todayIso = "2027-01-01",
        )
        assertTrue(daily.isValid)
        assertEquals(listOf("2027-02-10"), daily.expandedDates)

        val weekly = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeNightShift.id,
                startDateIso = "2027-02-01",
                endDateIso = "",
                assignmentType = ShiftAssignmentType.WEEKLY,
            ),
            employee = activeEmployee,
            shift = activeNightShift,
            todayIso = "2027-01-01",
        )
        assertTrue(weekly.isValid)
        assertEquals(7, weekly.expandedDates.size)
        assertEquals("2027-02-07", weekly.expandedDates.last())

        val monthly = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeDayShift.id,
                startDateIso = "2027-02-01",
                endDateIso = "",
                assignmentType = ShiftAssignmentType.MONTHLY,
            ),
            employee = activeEmployee,
            shift = activeDayShift,
            todayIso = "2027-01-01",
        )
        assertTrue(monthly.isValid)
        assertEquals(28, monthly.expandedDates.size)
        assertEquals("2027-02-28", monthly.expandedDates.last())
    }

    @Test
    fun rejectsInvalidRangeExceedingMaxSpanAndPastDates() {
        val reversed = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeDayShift.id,
                startDateIso = "2027-02-10",
                endDateIso = "2027-02-05",
                assignmentType = ShiftAssignmentType.WEEKLY,
            ),
            employee = activeEmployee,
            shift = activeDayShift,
        )
        assertFalse(reversed.isValid)

        val tooLong = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeDayShift.id,
                startDateIso = "2027-01-01",
                endDateIso = "2027-04-01",
                assignmentType = ShiftAssignmentType.MONTHLY,
            ),
            employee = activeEmployee,
            shift = activeDayShift,
        )
        assertFalse(tooLong.isValid)

        val past = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeDayShift.id,
                startDateIso = "2026-12-01",
                endDateIso = "2026-12-03",
                assignmentType = ShiftAssignmentType.WEEKLY,
            ),
            employee = activeEmployee,
            shift = activeDayShift,
            todayIso = "2027-01-01",
        )
        assertFalse(past.isValid)

        val dailyMismatch = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(
                employeeId = activeEmployee.id,
                shiftId = activeDayShift.id,
                startDateIso = "2027-02-01",
                endDateIso = "2027-02-02",
                assignmentType = ShiftAssignmentType.DAILY,
            ),
            employee = activeEmployee,
            shift = activeDayShift,
        )
        assertFalse(dailyMismatch.isValid)
    }

    @Test
    fun rejectsInactiveEntitiesCrossHospitalAndOverlappingActiveAssignments() {
        assertFalse(
            ShiftAssignmentPolicy.validateAssignment(
                hospId,
                ShiftAssignmentFormInput(inactiveEmployee.id, activeDayShift.id, "2027-01-10", "2027-01-10"),
                inactiveEmployee,
                activeDayShift,
            ).isValid,
        )
        assertFalse(
            ShiftAssignmentPolicy.validateAssignment(
                hospId,
                ShiftAssignmentFormInput(activeEmployee.id, inactiveShift.id, "2027-01-10", "2027-01-10"),
                activeEmployee,
                inactiveShift,
            ).isValid,
        )
        assertFalse(
            ShiftAssignmentPolicy.validateAssignment(
                hospId,
                ShiftAssignmentFormInput(otherHospitalEmployee.id, activeDayShift.id, "2027-01-10", "2027-01-10"),
                otherHospitalEmployee,
                activeDayShift,
            ).isValid,
        )
        assertFalse(
            ShiftAssignmentPolicy.validateAssignment(
                hospId,
                ShiftAssignmentFormInput(activeEmployee.id, otherHospitalShift.id, "2027-01-10", "2027-01-10"),
                activeEmployee,
                otherHospitalShift,
            ).isValid,
        )

        val existingActive = listOf(sampleAssignment(start = "2027-01-05", end = "2027-01-11"))
        val overlap = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(activeEmployee.id, activeDayShift.id, "2027-01-10", "2027-01-14", ShiftAssignmentType.WEEKLY),
            employee = activeEmployee,
            shift = activeDayShift,
            existingAssignments = existingActive,
        )
        assertFalse(overlap.isValid)

        // Cancelled assignment does not block slot reuse
        val cancelledOnly = listOf(sampleAssignment(start = "2027-01-05", end = "2027-01-11", status = ShiftAssignmentStatus.CANCELLED.name))
        val reuseOk = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospId,
            input = ShiftAssignmentFormInput(activeEmployee.id, activeDayShift.id, "2027-01-10", "2027-01-14", ShiftAssignmentType.WEEKLY),
            employee = activeEmployee,
            shift = activeDayShift,
            existingAssignments = cancelledOnly,
        )
        assertTrue(reuseOk.isValid)

        // Self-edit exclusion ignores current assignment ID
        val selfEdit = ShiftAssignmentPolicy.hasOverlappingActiveAssignment(
            employeeId = activeEmployee.id,
            startIso = "2027-01-05",
            endIso = "2027-01-11",
            existingAssignments = existingActive,
            excludeAssignmentId = "sha_1",
        )
        assertNull(selfEdit)
    }

    @Test
    fun overnightWindowUpdateEventClassificationAndBulkCountsWork() {
        val night = sampleAssignment(overnight = true)
        val day = sampleAssignment(id = "sha_2", shiftId = "shf_day", shiftCode = "MRN-WRD", overnight = false)
        assertEquals("22:00 – 06:00 (+1d)", ShiftAssignmentPolicy.effectiveShiftWindowLabel(night))
        assertEquals("08:00 – 16:00", ShiftAssignmentPolicy.effectiveShiftWindowLabel(day))

        assertEquals(
            PlatformAuditEventType.SHIFT_ASSIGNMENT_REASSIGNED,
            ShiftAssignmentPolicy.classifyUpdateEvent(night, "shf_day"),
        )
        assertEquals(
            PlatformAuditEventType.SHIFT_ASSIGNMENT_UPDATED,
            ShiftAssignmentPolicy.classifyUpdateEvent(night, "shf_ngt"),
        )

        val bulk = BulkAssignmentResult(
            listOf(
                BulkAssignmentItemResult("emp_1", "EMP-001", "Asha", true, "sha_1", "OK"),
                BulkAssignmentItemResult("emp_2", "EMP-002", "Ravi", false, null, "Overlap"),
                BulkAssignmentItemResult("emp_3", "EMP-003", "Meera", true, "sha_3", "OK"),
            ),
        )
        assertEquals(2, bulk.successCount)
        assertEquals(1, bulk.failureCount)
        assertNotNull(ShiftAssignmentPolicy.slotLockKey("emp_1", "2027-01-05"))
        assertEquals("emp_1_2027-01-05", ShiftAssignmentPolicy.slotLockKey("emp_1", "2027-01-05"))
    }

    @Test
    fun calendarExpansionAndEmployeeScheduleSummaryCategorizeCorrectly() {
        val week = ShiftAssignmentPolicy.weekDatesContaining("2027-01-06")
        assertEquals(7, week.size)
        assertEquals("2027-01-04", week.first())
        assertEquals("2027-01-10", week.last())

        val month = ShiftAssignmentPolicy.monthDatesContaining("2027-02-14")
        assertEquals(28, month.size)

        val todayShift = sampleAssignment(id = "today", start = "2027-01-05", end = "2027-01-07")
        val upcomingShift = sampleAssignment(id = "next", start = "2027-01-09", end = "2027-01-12")
        val cancelledShift = sampleAssignment(id = "can", start = "2027-01-01", end = "2027-01-02", status = ShiftAssignmentStatus.CANCELLED.name)
        val all = listOf(todayShift, upcomingShift, cancelledShift)

        val onJan6 = ShiftAssignmentPolicy.assignmentsOnDate(all, "2027-01-06")
        assertEquals(listOf("today"), onJan6.map { it.id })

        val summary = ShiftAssignmentPolicy.buildEmployeeScheduleSummary(all, "2027-01-06")
        assertEquals(listOf("today"), summary.todayAssignments.map { it.id })
        assertEquals(listOf("next"), summary.upcomingAssignments.map { it.id })
        assertEquals(2, summary.weeklyAssignments.size)
        assertEquals(2, summary.monthlyAssignments.size)
        assertEquals(3, summary.historyAssignments.size)
    }

    @Test
    fun rbacEnforcesHospitalAdminAndShiftRosterMgmtPermissionOnly() {
        assertTrue(ShiftAssignmentPolicy.canManageAssignments(UserRole.HOSPITAL_ADMIN, hospId, hospId))
        assertFalse(ShiftAssignmentPolicy.canManageAssignments(UserRole.HOSPITAL_ADMIN, "hosp_b", hospId))
        assertFalse(ShiftAssignmentPolicy.canManageAssignments(UserRole.HR_MANAGER, hospId, hospId, HrPermissions(), true))
        assertTrue(
            ShiftAssignmentPolicy.canManageAssignments(
                UserRole.HR_MANAGER,
                hospId,
                hospId,
                HrPermissions(shiftRosterMgmt = true),
                true,
            ),
        )
        assertFalse(
            ShiftAssignmentPolicy.canManageAssignments(
                UserRole.HR_MANAGER,
                hospId,
                hospId,
                HrPermissions(shiftRosterMgmt = true),
                false,
            ),
        )
        assertFalse(ShiftAssignmentPolicy.canManageAssignments(UserRole.EMPLOYEE, hospId, hospId))
        assertFalse(ShiftAssignmentPolicy.canManageAssignments(UserRole.SUPER_ADMIN, null, hospId))
    }

    @Test
    fun workspaceCalendarAndEmployeeScheduleScreensRenderProperly() {
        val assignments = listOf(sampleAssignment())
        val summary = ShiftAssignmentPolicy.buildEmployeeScheduleSummary(assignments, "2027-01-06")

        composeRule.setContent {
            MedStaffTheme {
                ShiftAssignmentWorkspaceScreen(
                    assignments = assignments,
                    departments = listOf(Department(id = "dept_icu", hospitalId = hospId, name = "ICU", active = true)),
                    shifts = listOf(activeNightShift),
                    filter = ShiftAssignmentFilter(),
                    canManage = true,
                    errorMessage = null,
                    onSearchChanged = {},
                    onStatusFilterSelected = {},
                    onDepartmentFilterSelected = {},
                    onShiftFilterSelected = {},
                    onAssignClicked = {},
                    onBulkAssignClicked = {},
                    onCalendarClicked = {},
                    onEditClicked = {},
                    onHistoryClicked = {},
                    onCancelConfirmed = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("sa_assign_button").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_bulk_assign_button").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_calendar_button").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_workspace_list").performScrollToNode(hasTestTag("sa_item_sha_1"))
        composeRule.onNodeWithTag("sa_item_sha_1").assertIsDisplayed()
    }

    @Test
    fun calendarAndEmployeeReadOnlyScreensRenderWithoutMutationControls() {
        val assignments = listOf(sampleAssignment())
        val summary = ShiftAssignmentPolicy.buildEmployeeScheduleSummary(assignments, "2027-01-06")

        composeRule.setContent {
            MedStaffTheme {
                ShiftCalendarScreen(
                    assignments = assignments,
                    anchorDateIso = "2027-01-06",
                    mode = ShiftCalendarViewMode.WEEKLY,
                    grouping = ShiftScheduleGrouping.EMPLOYEE,
                    canManage = false,
                    onModeChanged = {},
                    onGroupingChanged = {},
                    onShiftAnchorDate = {},
                    onAddForDate = {},
                    onEditClicked = {},
                    onHistoryClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("sa_cal_mode_DAILY").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_cal_mode_WEEKLY").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_cal_mode_MONTHLY").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_cal_add_button").assertDoesNotExist()
    }

    @Test
    fun employeeScheduleScreenIsReadOnlyAndShowsTodayTab() {
        val assignments = listOf(sampleAssignment())
        val summary = ShiftAssignmentPolicy.buildEmployeeScheduleSummary(assignments, "2027-01-06")

        composeRule.setContent {
            MedStaffTheme {
                EmployeeShiftScheduleScreen(
                    summary = summary,
                    todayIso = "2027-01-06",
                    onViewHistory = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("sa_emp_tab_0").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_emp_item_sha_1").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_assign_button").assertDoesNotExist()
        composeRule.onNodeWithTag("sa_bulk_assign_button").assertDoesNotExist()
    }
}
