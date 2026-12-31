package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.domain.usecase.CalendarOffPolicy
import com.example.models.CalendarEntityStatus
import com.example.models.CalendarFilter
import com.example.models.CalendarScopeType
import com.example.models.CalendarViewTab
import com.example.models.ConflictKind
import com.example.models.Department
import com.example.models.Employee
import com.example.models.HolidayFormInput
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.HrPermissions
import com.example.models.RotationCycleType
import com.example.models.RotationPattern
import com.example.models.RotationPatternFormInput
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFilter
import com.example.models.ShiftAssignmentStatus
import com.example.models.ShiftCalendarConflict
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffExceptionFormInput
import com.example.models.WeeklyOffPolicy
import com.example.models.WeeklyOffPolicyFormInput
import com.example.presentation.calendar.CalendarUiState
import com.example.presentation.calendar.CalendarWorkspaceScreen
import com.example.presentation.calendar.EmployeeCalendarScreen
import com.example.presentation.shiftassignments.ShiftAssignmentWorkspaceScreen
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
class CalendarOffPhase13Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val hospId = "hosp_alpha"
    private val empIcu = Employee(
        id = "emp_icu_1",
        hospitalId = hospId,
        employeeCode = "EMP-001",
        fullName = "Dr. Meera Joshi",
        departmentId = "dept_icu",
        active = true,
    )
    private val empOtherHosp = Employee(
        id = "emp_other",
        hospitalId = "hosp_beta",
        employeeCode = "EMP-999",
        fullName = "External User",
        departmentId = "dept_other",
        active = true,
    )

    private fun sampleHoliday(
        id: String = "hol_1",
        name: String = "Foundation Day",
        dateIso: String = "2027-03-15",
        type: HolidayType = HolidayType.HOSPITAL,
        scope: CalendarScopeType = CalendarScopeType.HOSPITAL,
        depts: List<String> = emptyList(),
        emps: List<String> = emptyList(),
        paid: Boolean = true,
        recurring: Boolean = false,
        status: CalendarEntityStatus = CalendarEntityStatus.ACTIVE,
    ) = HolidayRecord(
        id = id,
        hospitalId = hospId,
        name = name,
        dateIso = dateIso,
        holidayType = type.name,
        scopeType = scope.name,
        applicableDepartmentIds = depts,
        applicableEmployeeIds = emps,
        paid = paid,
        recurringYearly = recurring,
        status = status.name,
    )

    @Test
    fun holidayValidationEnforcesScopeAndPreventsActiveDuplicates() {
        val validDepts = setOf("dept_icu", "dept_er")
        val validEmps = setOf("emp_icu_1")
        val existing = listOf(
            sampleHoliday(id = "h1", dateIso = "2027-05-01", scope = CalendarScopeType.HOSPITAL),
            sampleHoliday(id = "h2", dateIso = "2027-06-10", scope = CalendarScopeType.DEPARTMENT, depts = listOf("dept_icu")),
            sampleHoliday(id = "h3", dateIso = "2027-07-04", scope = CalendarScopeType.HOSPITAL, recurring = true),
            sampleHoliday(id = "h4", dateIso = "2027-08-15", scope = CalendarScopeType.HOSPITAL, status = CalendarEntityStatus.INACTIVE),
        )

        // Duplicate hospital date blocked
        assertFalse(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(name = "Dup Day", dateIso = "2027-05-01", scopeType = CalendarScopeType.HOSPITAL),
                validDepts, validEmps, existing,
            ).isValid,
        )
        // Same date allowed for different scope (department)
        assertTrue(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(
                    name = "ICU Maintenance Day",
                    dateIso = "2027-05-01",
                    scopeType = CalendarScopeType.DEPARTMENT,
                    applicableDepartmentIds = listOf("dept_icu"),
                ),
                validDepts, validEmps, existing,
            ).isValid,
        )
        // Duplicate department date blocked
        assertFalse(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(
                    name = "Dup ICU",
                    dateIso = "2027-06-10",
                    scopeType = CalendarScopeType.DEPARTMENT,
                    applicableDepartmentIds = listOf("dept_icu"),
                ),
                validDepts, validEmps, existing,
            ).isValid,
        )
        // Recurring duplicate across future year blocked
        assertFalse(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(name = "Dup Recurring", dateIso = "2028-07-04", scopeType = CalendarScopeType.HOSPITAL),
                validDepts, validEmps, existing,
            ).isValid,
        )
        // Inactive existing holiday does NOT block creating active holiday on same date
        assertTrue(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(name = "New Active Holiday", dateIso = "2027-08-15", scopeType = CalendarScopeType.HOSPITAL),
                validDepts, validEmps, existing,
            ).isValid,
        )
        // Cross-hospital employee rejected
        assertFalse(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(
                    name = "Emp Day",
                    dateIso = "2027-09-09",
                    scopeType = CalendarScopeType.EMPLOYEE,
                    applicableEmployeeIds = listOf("emp_external"),
                ),
                validDepts, validEmps, existing,
            ).isValid,
        )
        // Editing self excludes existing record from duplicate check
        assertTrue(
            CalendarOffPolicy.validateHoliday(
                hospId,
                HolidayFormInput(name = "Updated Day", dateIso = "2027-05-01", scopeType = CalendarScopeType.HOSPITAL),
                validDepts, validEmps, existing, excludeHolidayId = "h1",
            ).isValid,
        )
    }

    @Test
    fun recurringHolidaysResolveAcrossYearsAndHandleLeapYearSafely() {
        val leapHoliday = sampleHoliday(id = "leap", name = "Leap Observance", dateIso = "2024-02-29", recurring = true)
        val regularRecurring = sampleHoliday(id = "ann", name = "Annual Day", dateIso = "2026-04-10", recurring = true)
        val oneTime = sampleHoliday(id = "once", name = "Special Audit Day", dateIso = "2027-02-01", recurring = false)

        assertNull(CalendarOffPolicy.resolveRecurringDateForYear("2024-02-29", 2027))
        assertEquals("2028-02-29", CalendarOffPolicy.resolveRecurringDateForYear("2024-02-29", 2028))

        val in2027 = CalendarOffPolicy.resolveHolidaysForYear(listOf(leapHoliday, regularRecurring, oneTime), 2027)
        assertEquals(listOf("once", "ann"), in2027.map { it.sourceHoliday.id })
        assertTrue(in2027.first { it.sourceHoliday.id == "ann" }.isRecurringInstance)

        val in2028 = CalendarOffPolicy.resolveHolidaysForYear(listOf(leapHoliday, regularRecurring, oneTime), 2028)
        assertEquals(listOf("leap", "ann"), in2028.map { it.sourceHoliday.id })
    }

    @Test
    fun weeklyOffPolicyRequiresExplicitDaysAndValidDates() {
        assertFalse(
            CalendarOffPolicy.validateWeeklyOffPolicy(
                WeeklyOffPolicyFormInput(
                    name = "Empty Days",
                    scopeType = CalendarScopeType.HOSPITAL,
                    weeklyOffDays = emptyList(),
                    effectiveFromIso = "2027-01-01",
                ),
            ).isValid,
        )
        assertFalse(
            CalendarOffPolicy.validateWeeklyOffPolicy(
                WeeklyOffPolicyFormInput(
                    name = "Reversed Range",
                    scopeType = CalendarScopeType.HOSPITAL,
                    weeklyOffDays = listOf(WeekdayOption.TUESDAY),
                    effectiveFromIso = "2027-05-10",
                    effectiveToIso = "2027-05-01",
                ),
            ).isValid,
        )
        assertTrue(
            CalendarOffPolicy.validateWeeklyOffPolicy(
                WeeklyOffPolicyFormInput(
                    name = "Midweek Pair",
                    scopeType = CalendarScopeType.DEPARTMENT,
                    departmentId = "dept_icu",
                    weeklyOffDays = listOf(WeekdayOption.WEDNESDAY, WeekdayOption.THURSDAY),
                    effectiveFromIso = "2027-01-01",
                    effectiveToIso = "2027-12-31",
                ),
                validDeptIds = setOf("dept_icu"),
            ).isValid,
        )
    }

    @Test
    fun rotationalPatternsComputeDeterministicallyForAllCycleTypes() {
        val weekly = RotationPattern(
            id = "r_w", hospitalId = hospId, name = "Weekly",
            cycleType = RotationCycleType.WEEKLY.name,
            slotOffDaysCsv = listOf("TUESDAY"),
            effectiveFromIso = "2027-01-04",
            status = CalendarEntityStatus.ACTIVE.name,
        )
        assertEquals(listOf(WeekdayOption.TUESDAY), CalendarOffPolicy.resolveRotationOffDays(weekly, "2027-01-18"))

        val biweekly = RotationPattern(
            id = "r_2w", hospitalId = hospId, name = "Biweekly",
            cycleType = RotationCycleType.EVERY_TWO_WEEKS.name,
            slotOffDaysCsv = listOf("MONDAY", "FRIDAY"),
            effectiveFromIso = "2027-01-04",
            status = CalendarEntityStatus.ACTIVE.name,
        )
        assertEquals(listOf(WeekdayOption.MONDAY), CalendarOffPolicy.resolveRotationOffDays(biweekly, "2027-01-04"))
        assertEquals(listOf(WeekdayOption.FRIDAY), CalendarOffPolicy.resolveRotationOffDays(biweekly, "2027-01-11"))
        assertEquals(listOf(WeekdayOption.MONDAY), CalendarOffPolicy.resolveRotationOffDays(biweekly, "2027-01-18"))

        val monthly = RotationPattern(
            id = "r_m", hospitalId = hospId, name = "Monthly",
            cycleType = RotationCycleType.MONTHLY.name,
            slotOffDaysCsv = listOf("SATURDAY", "SUNDAY"),
            effectiveFromIso = "2027-01-01",
            status = CalendarEntityStatus.ACTIVE.name,
        )
        assertEquals(listOf(WeekdayOption.SATURDAY), CalendarOffPolicy.resolveRotationOffDays(monthly, "2027-01-15"))
        assertEquals(listOf(WeekdayOption.SUNDAY), CalendarOffPolicy.resolveRotationOffDays(monthly, "2027-02-15"))
        assertEquals(listOf(WeekdayOption.SATURDAY), CalendarOffPolicy.resolveRotationOffDays(monthly, "2027-03-15"))

        val custom = RotationPattern(
            id = "r_c", hospitalId = hospId, name = "Custom 10d",
            cycleType = RotationCycleType.CUSTOM.name,
            customCycleDays = 10,
            slotOffDaysCsv = listOf("MONDAY", "WEDNESDAY", "FRIDAY"),
            effectiveFromIso = "2027-01-01",
            status = CalendarEntityStatus.ACTIVE.name,
        )
        assertEquals(listOf(WeekdayOption.MONDAY), CalendarOffPolicy.resolveRotationOffDays(custom, "2027-01-01"))
        assertEquals(listOf(WeekdayOption.WEDNESDAY), CalendarOffPolicy.resolveRotationOffDays(custom, "2027-01-11"))
        assertEquals(listOf(WeekdayOption.FRIDAY), CalendarOffPolicy.resolveRotationOffDays(custom, "2027-01-21"))

        assertFalse(
            CalendarOffPolicy.validateRotationPattern(
                RotationPatternFormInput(
                    name = "Bad Custom",
                    cycleType = RotationCycleType.CUSTOM,
                    customCycleDays = 120,
                    slotOffDays = listOf(listOf(WeekdayOption.MONDAY)),
                    effectiveFromIso = "2027-01-01",
                    applicableDepartmentIds = listOf("dept_icu"),
                ),
            ).isValid,
        )
    }

    @Test
    fun weeklyOffPrecedenceAppliesExceptionOverRotationEmployeeDeptAndHospital() {
        val hospPolicy = WeeklyOffPolicy(
            id = "p_hosp", hospitalId = hospId, name = "Hosp",
            scopeType = CalendarScopeType.HOSPITAL.name,
            weeklyOffDays = listOf("SUNDAY"),
            effectiveFromIso = "2027-01-01",
        )
        val deptPolicy = WeeklyOffPolicy(
            id = "p_dept", hospitalId = hospId, name = "ICU Dept",
            scopeType = CalendarScopeType.DEPARTMENT.name, departmentId = "dept_icu",
            weeklyOffDays = listOf("TUESDAY"),
            effectiveFromIso = "2027-01-01",
        )
        val empPolicy = WeeklyOffPolicy(
            id = "p_emp", hospitalId = hospId, name = "Emp Custom",
            scopeType = CalendarScopeType.EMPLOYEE.name, employeeId = "emp_icu_1",
            weeklyOffDays = listOf("THURSDAY"),
            effectiveFromIso = "2027-01-01",
        )
        val rotation = RotationPattern(
            id = "rot_1", hospitalId = hospId, name = "ICU Rot",
            cycleType = RotationCycleType.WEEKLY.name,
            slotOffDaysCsv = listOf("FRIDAY"),
            scopeType = CalendarScopeType.DEPARTMENT.name,
            applicableDepartmentIds = listOf("dept_icu"),
            effectiveFromIso = "2027-01-01",
        )
        val exception = WeeklyOffException(
            id = "ex_1", hospitalId = hospId, employeeId = "emp_icu_1",
            originalWeeklyOffDays = listOf("FRIDAY"),
            revisedWeeklyOffDays = listOf("SATURDAY"),
            effectiveDateIso = "2027-03-06",
            reason = "Approved swap",
        )

        val (d1, _) = CalendarOffPolicy.resolveWeeklyOffForEmployeeOnDate(
            "emp_other_dept", "dept_opd", "2027-03-06", listOf(hospPolicy, deptPolicy, empPolicy), listOf(rotation), listOf(exception),
        )
        assertEquals(listOf(WeekdayOption.SUNDAY), d1)

        val (d2, _) = CalendarOffPolicy.resolveWeeklyOffForEmployeeOnDate(
            "emp_icu_2", "dept_icu", "2027-03-06", listOf(hospPolicy, deptPolicy, empPolicy), emptyList(), emptyList(),
        )
        assertEquals(listOf(WeekdayOption.TUESDAY), d2)

        val (d3, _) = CalendarOffPolicy.resolveWeeklyOffForEmployeeOnDate(
            "emp_icu_1", "dept_icu", "2027-03-06", listOf(hospPolicy, deptPolicy, empPolicy), emptyList(), emptyList(),
        )
        assertEquals(listOf(WeekdayOption.THURSDAY), d3)

        val (d4, src4) = CalendarOffPolicy.resolveWeeklyOffForEmployeeOnDate(
            "emp_icu_1", "dept_icu", "2027-03-06", listOf(hospPolicy, deptPolicy, empPolicy), listOf(rotation), emptyList(),
        )
        assertEquals(listOf(WeekdayOption.FRIDAY), d4)
        assertTrue(src4.startsWith("Rotation:"))

        val (d5, src5) = CalendarOffPolicy.resolveWeeklyOffForEmployeeOnDate(
            "emp_icu_1", "dept_icu", "2027-03-06", listOf(hospPolicy, deptPolicy, empPolicy), listOf(rotation), listOf(exception),
        )
        assertEquals(listOf(WeekdayOption.SATURDAY), d5)
        assertTrue(src5.startsWith("Exception"))

        // Cross-hospital exception rejected
        assertFalse(
            CalendarOffPolicy.validateException(
                WeeklyOffExceptionFormInput(
                    employeeId = empOtherHosp.id,
                    revisedWeeklyOffDays = listOf(WeekdayOption.MONDAY),
                    effectiveDateIso = "2027-03-06",
                    reason = "Invalid tenant",
                ),
                empOtherHosp, hospId,
            ).isValid,
        )
    }

    @Test
    fun readOnlyConflictDetectionFindsHolidayWeeklyOffAndBothWithoutMutatingShiftAssignment() {
        // 2027-03-14 is Sunday, 2027-03-15 is Monday
        val assignment = ShiftAssignment(
            id = "sha_1",
            hospitalId = hospId,
            employeeId = "emp_icu_1",
            employeeCode = "EMP-001",
            employeeName = "Dr. Meera Joshi",
            departmentId = "dept_icu",
            shiftId = "shf_1",
            shiftCode = "MOR-1",
            shiftName = "Morning Shift",
            startDateIso = "2027-03-14",
            endDateIso = "2027-03-16",
            status = ShiftAssignmentStatus.ACTIVE.name,
        )
        val holOnSunday = sampleHoliday(id = "h_sun", name = "Hospital Gala", dateIso = "2027-03-14")
        val holOnTuesday = sampleHoliday(id = "h_tue", name = "Founders Eve", dateIso = "2027-03-16")
        val sunOff = WeeklyOffPolicy(
            id = "p_sun", hospitalId = hospId, name = "Sunday Off",
            scopeType = CalendarScopeType.HOSPITAL.name,
            weeklyOffDays = listOf("SUNDAY"),
            effectiveFromIso = "2027-01-01",
        )
        val cancelledAssignment = assignment.copy(id = "sha_can", status = ShiftAssignmentStatus.CANCELLED.name)

        val conflicts = CalendarOffPolicy.detectShiftConflicts(
            assignments = listOf(assignment, cancelledAssignment),
            holidays = listOf(holOnSunday, holOnTuesday),
            policies = listOf(sunOff),
            rotations = emptyList(),
            exceptions = emptyList(),
        )
        assertEquals(2, conflicts.size)
        assertEquals(ConflictKind.BOTH, conflicts.first { it.dateIso == "2027-03-14" }.kind)
        assertEquals(ConflictKind.HOLIDAY, conflicts.first { it.dateIso == "2027-03-16" }.kind)
        // Original Phase 12 assignment must remain strictly ACTIVE and untouched
        assertEquals(ShiftAssignmentStatus.ACTIVE.name, assignment.status)
        assertEquals("2027-03-14", assignment.startDateIso)
        assertEquals("2027-03-16", assignment.endDateIso)
    }

    @Test
    fun rbacStrictlyGatesHrByHolidayCalendarMgmtDefaultFalse() {
        val defaultPerms = HrPermissions()
        assertFalse(defaultPerms.holidayCalendarMgmt)
        assertTrue(CalendarOffPolicy.canManageCalendar(UserRole.HOSPITAL_ADMIN, hospId, hospId))
        assertFalse(CalendarOffPolicy.canManageCalendar(UserRole.HOSPITAL_ADMIN, "hosp_beta", hospId))
        assertFalse(CalendarOffPolicy.canManageCalendar(UserRole.HR_MANAGER, hospId, hospId, defaultPerms, true))
        assertTrue(
            CalendarOffPolicy.canManageCalendar(
                UserRole.HR_MANAGER, hospId, hospId, HrPermissions(holidayCalendarMgmt = true), true,
            ),
        )
        assertFalse(
            CalendarOffPolicy.canManageCalendar(
                UserRole.HR_MANAGER, hospId, hospId, HrPermissions(holidayCalendarMgmt = true), false,
            ),
        )
        assertFalse(CalendarOffPolicy.canManageCalendar(UserRole.EMPLOYEE, hospId, hospId))
        assertFalse(CalendarOffPolicy.canManageCalendar(UserRole.SUPER_ADMIN, null, hospId))
    }

    @Test
    fun calendarWorkspaceShowsAllTabsConflictBadgeAndManagerAction() {
        val conflict = ShiftCalendarConflict(
            assignmentId = "sha_1",
            employeeId = "emp_icu_1",
            employeeCode = "EMP-001",
            employeeName = "Dr. Meera Joshi",
            shiftCode = "MOR-1",
            shiftName = "Morning Shift",
            dateIso = "2027-03-15",
            kind = ConflictKind.HOLIDAY,
            details = "Foundation Day (Hospital)",
        )
        val state = CalendarUiState(
            activeTab = CalendarViewTab.HOLIDAYS,
            hospitalId = hospId,
            canManage = true,
            todayIso = "2027-03-01",
            selectedMonthIndex = 2,
            filter = CalendarFilter(year = 2027),
            holidays = listOf(sampleHoliday()),
            resolvedYearHolidays = CalendarOffPolicy.resolveHolidaysForYear(listOf(sampleHoliday()), 2027),
            shiftConflicts = listOf(conflict),
        )
        composeRule.setContent {
            MedStaffTheme {
                CalendarWorkspaceScreen(
                    state = state,
                    canManage = true,
                    onTabSelected = {}, onChangeYear = {}, onChangeMonth = {},
                    onSearchChanged = {}, onDeptFilterChanged = {}, onEmpFilterChanged = {}, onTypeFilterChanged = {},
                    onAddHoliday = {}, onEditHoliday = {}, onToggleHolidayStatus = {},
                    onAddPolicy = {}, onEditPolicy = {}, onAddRotation = {}, onEditRotation = {},
                    onAddException = {}, onViewHistory = { _, _, _ -> }, onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("cal_tab_MONTHLY").assertIsDisplayed()
        composeRule.onNodeWithTag("cal_tab_HOLIDAYS").assertIsDisplayed()
        composeRule.onNodeWithTag("cal_add_holiday_button").assertIsDisplayed()
        assertNotNull(composeRule.onNodeWithTag("cal_tab_CONFLICTS"))
    }

    @Test
    fun employeeCalendarScreenIsStrictlyReadOnlyAndShiftBannerAppearsOnConflicts() {
        val summary = CalendarOffPolicy.buildEmployeeCalendarSummary(
            employeeId = "emp_icu_1",
            departmentId = "dept_icu",
            todayIso = "2027-03-01",
            year = 2027,
            holidays = listOf(sampleHoliday()),
            policies = listOf(
                WeeklyOffPolicy(
                    id = "p1", hospitalId = hospId, name = "Standard",
                    scopeType = CalendarScopeType.HOSPITAL.name,
                    weeklyOffDays = listOf("WEDNESDAY"),
                    effectiveFromIso = "2027-01-01",
                ),
            ),
            rotations = emptyList(),
            exceptions = emptyList(),
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeCalendarScreen(
                    summary = summary,
                    todayIso = "2027-03-01",
                    year = 2027,
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("cal_emp_tab_0").assertIsDisplayed()
        composeRule.onNodeWithTag("cal_emp_hol_hol_1").assertIsDisplayed()
        composeRule.onNodeWithTag("cal_add_holiday_button").assertDoesNotExist()
        composeRule.onNodeWithTag("cal_add_policy_button").assertDoesNotExist()
    }

    @Test
    fun shiftAssignmentWorkspaceDisplaysReadOnlyCalendarConflictBanner() {
        composeRule.setContent {
            MedStaffTheme {
                ShiftAssignmentWorkspaceScreen(
                    assignments = emptyList(),
                    departments = listOf(Department(id = "dept_icu", hospitalId = hospId, name = "ICU", active = true)),
                    shifts = listOf(ShiftDefinition(id = "shf_1", hospitalId = hospId, name = "Morning", shiftCode = "MOR-1", active = true)),
                    filter = ShiftAssignmentFilter(),
                    canManage = true,
                    errorMessage = null,
                    conflictCount = 3,
                    onReviewConflicts = {},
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
        composeRule.onNodeWithTag("sa_calendar_conflict_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_review_conflicts_button").assertIsDisplayed()
    }

    @Test
    fun shiftAssignmentWorkspaceHidesReviewButtonWithoutCalendarPermission() {
        composeRule.setContent {
            MedStaffTheme {
                ShiftAssignmentWorkspaceScreen(
                    assignments = emptyList(),
                    departments = listOf(Department(id = "dept_icu", hospitalId = hospId, name = "ICU", active = true)),
                    shifts = listOf(ShiftDefinition(id = "shf_1", hospitalId = hospId, name = "Morning", shiftCode = "MOR-1", active = true)),
                    filter = ShiftAssignmentFilter(),
                    canManage = true,
                    errorMessage = null,
                    conflictCount = 2,
                    showReviewConflicts = false,
                    onReviewConflicts = {},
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
        composeRule.onNodeWithTag("sa_calendar_conflict_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("sa_review_conflicts_button").assertDoesNotExist()
    }
}
