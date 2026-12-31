package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.domain.usecase.ShiftPolicy
import com.example.models.BreakType
import com.example.models.Department
import com.example.models.HalfDayEvaluationPolicy
import com.example.models.HrPermissions
import com.example.models.LateMarkAction
import com.example.models.PlatformAuditEventType
import com.example.models.ShiftBreakEntry
import com.example.models.ShiftDayOfWeek
import com.example.models.ShiftDefinition
import com.example.models.ShiftFilter
import com.example.models.ShiftFormInput
import com.example.models.ShiftStatus
import com.example.models.ShiftType
import com.example.models.UserRole
import com.example.presentation.shifts.ShiftDashboardScreen
import com.example.presentation.shifts.ShiftDetailScreen
import com.example.presentation.shifts.ShiftFormScreen
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShiftPhase11Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val activeDept = Department(id = "dept_icu", hospitalId = "hosp_a", name = "ICU", active = true)
    private val inactiveDept = Department(id = "dept_old", hospitalId = "hosp_a", name = "Archive", active = false)
    private val otherHospitalDept = Department(id = "dept_b", hospitalId = "hosp_b", name = "Other", active = true)

    private fun baseInput(
        name: String = "Night ICU",
        code: String = "ngt icu!",
        deptId: String? = "dept_icu",
        start: String = "22:00",
        end: String = "06:00",
        breakMin: Int = 30,
        breaks: List<ShiftBreakEntry> = emptyList(),
        grace: Int = 10,
        lateThreshold: Int = 15,
        halfDayWork: Int = 240,
        minWork: Int = 420,
        maxWork: Int = 540,
    ) = ShiftFormInput(
        name = name,
        shiftCode = code,
        description = "Overnight duty",
        departmentId = deptId,
        shiftType = ShiftType.NIGHT,
        startTimeLocal = start,
        endTimeLocal = end,
        hospitalTimezone = "Asia/Kolkata",
        breakDurationMinutes = breakMin,
        breaks = breaks,
        gracePeriodMinutes = grace,
        lateMarkAfterGrace = true,
        lateMarkThresholdMinutes = lateThreshold,
        maxLateMarksPerPeriod = 3,
        lateMarkPeriodDays = 30,
        lateMarkAction = LateMarkAction.WARNING,
        halfDayWorkingHoursMinutes = halfDayWork,
        halfDayThresholdMinutes = 120,
        minimumPresenceMinutes = 210,
        halfDayEvaluationPolicy = HalfDayEvaluationPolicy.BELOW_HOURS,
        minWorkingHoursMinutes = minWork,
        maxWorkingHoursMinutes = maxWork,
        weeklyWorkingDays = listOf(ShiftDayOfWeek.MON, ShiftDayOfWeek.TUE, ShiftDayOfWeek.WED),
    )

    @Test
    fun overnightShiftTimingCalculatesExact480MinutesGross() {
        val calc = ShiftPolicy.calculateShiftTiming(
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            breakDurationMinutes = 0,
            hospitalTimezone = "Asia/Kolkata",
        )
        assertTrue(calc.isValid)
        assertTrue(calc.overnight)
        assertEquals(480, calc.grossDurationMinutes)
        assertEquals(480, calc.netWorkingMinutes)
    }

    @Test
    fun paidAndUnpaidBreaksCalculateSeparatelyAndValidateWindowInsideOvernightShift() {
        val breaks = listOf(
            ShiftBreakEntry("Dinner", "23:30", "00:00", 0, BreakType.UNPAID.name),
            ShiftBreakEntry("Tea", "02:00", "02:15", 0, BreakType.PAID.name),
        )
        val calc = ShiftPolicy.calculateShiftTiming(
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            breakDurationMinutes = 0,
            breaks = breaks,
            hospitalTimezone = "Asia/Kolkata",
        )
        assertTrue(calc.isValid)
        assertEquals(480, calc.grossDurationMinutes)
        assertEquals(15, calc.paidBreakMinutes)
        assertEquals(30, calc.unpaidBreakMinutes)
        assertEquals(45, calc.totalBreakMinutes)
        assertEquals(450, calc.netWorkingMinutes)

        val outside = ShiftPolicy.calculateShiftTiming(
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            breakDurationMinutes = 0,
            breaks = listOf(ShiftBreakEntry("Bad", "12:00", "12:30", 0, BreakType.UNPAID.name)),
        )
        assertFalse(outside.isValid)
    }

    @Test
    fun breakGreaterOrEqualShiftDurationAndIdenticalTimesAreRejected() {
        val equalTimes = ShiftPolicy.calculateShiftTiming("09:00", "09:00", 0)
        assertFalse(equalTimes.isValid)
        val tooLongBreak = ShiftPolicy.calculateShiftTiming("09:00", "13:00", 240)
        assertFalse(tooLongBreak.isValid)
        val negativeBreak = ShiftPolicy.calculateShiftTiming("09:00", "17:00", -10)
        assertFalse(negativeBreak.isValid)
        val badTz = ShiftPolicy.calculateShiftTiming("09:00", "17:00", 30, hospitalTimezone = "Mars/Olympus")
        assertFalse(badTz.isValid)
    }

    @Test
    fun shiftCodeNormalizationAndValidationRules() {
        assertEquals("NGT-ICU_1", ShiftPolicy.normalizeShiftCode("  ngt-icu_1!! "))
        assertEquals("sc_ngt-icu_1", ShiftPolicy.shiftCodeIndexKey("NGT-ICU_1"))

        val valid = ShiftPolicy.validateShiftForm(baseInput(), "hosp_a", listOf(activeDept))
        assertTrue(valid.isValid)

        val generalAllowed = ShiftPolicy.validateShiftForm(baseInput(deptId = null), "hosp_a", listOf(activeDept))
        assertTrue(generalAllowed.isValid)

        val inactiveDenied = ShiftPolicy.validateShiftForm(baseInput(deptId = "dept_old"), "hosp_a", listOf(activeDept, inactiveDept))
        assertFalse(inactiveDenied.isValid)

        val inactivePreservedOnEdit = ShiftPolicy.validateShiftForm(
            baseInput(deptId = "dept_old"),
            "hosp_a",
            listOf(activeDept, inactiveDept),
            allowInactiveExistingDeptId = "dept_old",
        )
        assertTrue(inactivePreservedOnEdit.isValid)

        val crossHospitalDenied = ShiftPolicy.validateShiftForm(baseInput(deptId = "dept_b"), "hosp_a", listOf(activeDept, otherHospitalDept))
        assertFalse(crossHospitalDenied.isValid)

        val lateBeforeGrace = ShiftPolicy.validateShiftForm(baseInput(grace = 20, lateThreshold = 10), "hosp_a", listOf(activeDept))
        assertFalse(lateBeforeGrace.isValid)

        val halfDayExceedsMinWork = ShiftPolicy.validateShiftForm(baseInput(halfDayWork = 450, minWork = 420), "hosp_a", listOf(activeDept))
        assertFalse(halfDayExceedsMinWork.isValid)
    }

    @Test
    fun classifyUpdateEventsDetectsTimingBreakAttendanceAndStatusChanges() {
        val base = ShiftDefinition(
            id = "shf_1",
            hospitalId = "hosp_a",
            name = "Morning",
            shiftCode = "MRN-1",
            startTimeLocal = "08:00",
            endTimeLocal = "16:00",
            breakDurationMinutes = 30,
            unpaidBreakMinutes = 30,
            gracePeriodMinutes = 10,
            lateMarkThresholdMinutes = 15,
            active = true,
        )
        val timingChanged = base.copy(startTimeLocal = "07:30")
        assertTrue(ShiftPolicy.classifyUpdateEvents(base, timingChanged).contains(PlatformAuditEventType.SHIFT_TIMING_UPDATED))

        val breakChanged = base.copy(breakDurationMinutes = 45, unpaidBreakMinutes = 45)
        assertTrue(ShiftPolicy.classifyUpdateEvents(base, breakChanged).contains(PlatformAuditEventType.SHIFT_BREAK_POLICY_UPDATED))

        val graceChanged = base.copy(gracePeriodMinutes = 15)
        assertTrue(ShiftPolicy.classifyUpdateEvents(base, graceChanged).contains(PlatformAuditEventType.SHIFT_ATTENDANCE_POLICY_UPDATED))

        val deactivated = base.copy(active = false, status = ShiftStatus.INACTIVE.name)
        assertTrue(ShiftPolicy.classifyUpdateEvents(base, deactivated).contains(PlatformAuditEventType.SHIFT_DEACTIVATED))
    }

    @Test
    fun rbacReusesExistingShiftRosterMgmtPermissionAndBlocksEmployees() {
        assertTrue(ShiftPolicy.canManageShifts(UserRole.HOSPITAL_ADMIN, "hosp_a", "hosp_a"))
        assertFalse(ShiftPolicy.canManageShifts(UserRole.HOSPITAL_ADMIN, "hosp_b", "hosp_a"))
        assertTrue(
            ShiftPolicy.canManageShifts(
                UserRole.HR_MANAGER,
                "hosp_a",
                "hosp_a",
                HrPermissions(shiftRosterMgmt = true),
                hrAccountActive = true,
            ),
        )
        assertFalse(
            ShiftPolicy.canManageShifts(
                UserRole.HR_MANAGER,
                "hosp_a",
                "hosp_a",
                HrPermissions(shiftRosterMgmt = false),
                hrAccountActive = true,
            ),
        )
        assertFalse(
            ShiftPolicy.canManageShifts(
                UserRole.HR_MANAGER,
                "hosp_a",
                "hosp_a",
                HrPermissions(shiftRosterMgmt = true),
                hrAccountActive = false,
            ),
        )
        assertFalse(ShiftPolicy.canManageShifts(UserRole.EMPLOYEE, "hosp_a", "hosp_a"))
    }

    @Test
    fun dashboardScreenDisplaysStatsAndFilteredShifts() {
        val shift = ShiftDefinition(
            id = "shf_1",
            hospitalId = "hosp_a",
            name = "Night ICU",
            shiftCode = "NGT-ICU",
            departmentId = "dept_icu",
            departmentName = "ICU",
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            overnight = true,
            grossDurationMinutes = 480,
            netWorkingMinutes = 450,
            active = true,
        )
        val stats = ShiftPolicy.computeDashboardStats(listOf(shift), listOf(activeDept))
        composeRule.setContent {
            MedStaffTheme {
                ShiftDashboardScreen(
                    stats = stats,
                    filteredShifts = listOf(shift),
                    departments = listOf(activeDept),
                    filter = ShiftFilter(),
                    canManage = true,
                    errorMessage = null,
                    onSearchChanged = {},
                    onDepartmentFilterSelected = { _, _ -> },
                    onStatusFilterSelected = {},
                    onCreateClicked = {},
                    onShiftClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("shift_create_button").assertIsDisplayed()
        composeRule.onNodeWithTag("shift_dashboard_list").performScrollToNode(hasTestTag("shift_item_NGT-ICU"))
        composeRule.onNodeWithTag("shift_item_NGT-ICU").assertIsDisplayed()
        composeRule.onNodeWithText("Overnight").assertIsDisplayed()
    }

    @Test
    fun shiftFormAndDetailScreensRenderKeyControlsWithoutDelete() {
        val shift = ShiftDefinition(
            id = "shf_1",
            hospitalId = "hosp_a",
            name = "Night ICU",
            shiftCode = "NGT-ICU",
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            hospitalTimezone = "Asia/Kolkata",
            overnight = true,
            grossDurationMinutes = 480,
            unpaidBreakMinutes = 30,
            netWorkingMinutes = 450,
            active = true,
        )
        composeRule.setContent {
            MedStaffTheme {
                ShiftDetailScreen(
                    shift = shift,
                    canManage = true,
                    saving = false,
                    onEditClicked = {},
                    onHistoryClicked = {},
                    onSetActiveConfirmed = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("shift_detail_list").performScrollToNode(hasTestTag("shift_edit_button"))
        composeRule.onNodeWithTag("shift_edit_button").assertIsDisplayed()
        composeRule.onNodeWithTag("shift_detail_list").performScrollToNode(hasTestTag("shift_toggle_active_button"))
        composeRule.onNodeWithTag("shift_toggle_active_button").assertIsDisplayed()
        composeRule.onNodeWithTag("shift_detail_list").performScrollToNode(hasTestTag("shift_view_history_button"))
        composeRule.onNodeWithTag("shift_view_history_button").assertIsDisplayed()
        composeRule.onNodeWithText("Delete Shift").assertDoesNotExist()
    }

    @Test
    fun shiftFormShowsLiveTimingPreviewCard() {
        val shift = ShiftDefinition(
            id = "shf_1",
            hospitalId = "hosp_a",
            name = "Night ICU",
            shiftCode = "NGT-ICU",
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            hospitalTimezone = "Asia/Kolkata",
            unpaidBreakMinutes = 30,
            breakDurationMinutes = 30,
        )
        composeRule.setContent {
            MedStaffTheme {
                ShiftFormScreen(
                    editingShift = shift,
                    hospitalTimezone = "Asia/Kolkata",
                    activeDepartments = listOf(activeDept),
                    allDepartments = listOf(activeDept),
                    saving = false,
                    errorMessage = null,
                    onSubmit = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("shift_form_list").performScrollToNode(hasTestTag("shift_live_preview_card"))
        composeRule.onNodeWithTag("shift_live_preview_card").assertIsDisplayed()
        composeRule.onNodeWithText("Net working: 7h 30m (450m)").assertIsDisplayed()
    }
}
