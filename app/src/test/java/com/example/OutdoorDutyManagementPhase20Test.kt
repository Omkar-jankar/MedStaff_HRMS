package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.domain.usecase.OutdoorDutyManagementPolicy
import com.example.models.AttendanceLocationConfig
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.LocationReading
import com.example.models.OutdoorDutyApprovalMode
import com.example.models.OutdoorDutyCompletionStatus
import com.example.models.OutdoorDutyDashboardFilter
import com.example.models.OutdoorDutyEmployeeTab
import com.example.models.OutdoorDutyPolicyConfig
import com.example.models.OutdoorDutyPolicyFormInput
import com.example.models.OutdoorDutyReportType
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyRequestFormInput
import com.example.models.OutdoorDutyWorkflowStatus
import com.example.models.OutdoorDutyWorkspaceTab
import com.example.models.ShiftAssignment
import com.example.models.StaffShortageAlert
import com.example.models.WeeklyOffPolicy
import com.example.presentation.outdoorduty.AdminOutdoorDutyDashboardScreen
import com.example.presentation.outdoorduty.EmployeeOutdoorDutyScreen
import com.example.presentation.outdoorduty.OutdoorDutyUiState
import com.example.repositories.OutdoorDutyCallerAccess
import com.example.ui.theme.MedStaffTheme
import com.google.firebase.Timestamp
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
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OutdoorDutyManagementPhase20Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val activeEmp = Employee(
        id = "emp_1",
        hospitalId = "hosp_1",
        userId = "uid_emp_1",
        employeeCode = "EMP-001",
        fullName = "Dr. Meera Joshi",
        departmentId = "dept_med",
        designationId = "desig_mo",
        employmentType = "PERMANENT",
        employmentStatus = "ACTIVE",
        active = true,
    )

    private val basePolicy = OutdoorDutyPolicyConfig(
        id = "default",
        hospitalId = "hosp_1",
        policyName = "Field Outreach Policy",
        enabled = true,
        status = "ACTIVE",
        minNoticeHours = 2,
        maxDurationMinutes = 720,
        maxDaysPerMonth = 5,
        allowAdvanceRequests = true,
        allowEmergencyRequests = true,
        allowBackdatedRequests = false,
        approvalMode = OutdoorDutyApprovalMode.HR_THEN_ADMIN.name,
        requireSeparationOfDuties = true,
        requireGpsValidation = true,
        requireLiveSelfie = true,
        requireStartLocationValidation = true,
        requireEndLocationValidation = true,
        allowedDestinationDeviationMeters = 500,
        maxAccuracyMeters = 100,
        maxLocationAgeSeconds = 60,
        blockMockLocations = true,
    )

    @Test
    fun policyFormValidation_rejectsInvalidBoundsAndDates() {
        val bad = OutdoorDutyPolicyFormInput(
            policyName = "A",
            minNoticeHoursText = "-1",
            maxDurationMinutesText = "10",
            maxDaysPerMonthText = "40",
            allowedDestinationDeviationMetersText = "5",
            effectiveFromIso = "2027-05-10",
            effectiveToIso = "2027-05-01",
        )
        val errors = OutdoorDutyManagementPolicy.validatePolicyForm(bad)
        assertTrue(errors.size >= 5)

        val good = OutdoorDutyPolicyFormInput(
            policyName = "Standard Outdoor Duty",
            minNoticeHoursText = "2",
            maxDurationMinutesText = "600",
            maxDaysPerMonthText = "8",
            allowedDestinationDeviationMetersText = "500",
            effectiveFromIso = "2027-01-01",
            effectiveToIso = "2027-12-31",
        )
        assertTrue(OutdoorDutyManagementPolicy.validatePolicyForm(good).isEmpty())
    }

    @Test
    fun requestValidation_blocksOverlapEmergencyBackdatedAndInactiveEmployee() {
        val existing = listOf(
            OutdoorDutyRequest(
                id = "od_1",
                employeeId = "emp_1",
                employeeUserId = "uid_emp_1",
                dutyDateIso = "2027-03-10",
                endDateIso = "2027-03-10",
                plannedStartLocal = "09:00",
                plannedEndLocal = "13:00",
                status = OutdoorDutyWorkflowStatus.APPROVED.name,
            ),
        )
        val now = LocalDateTime.of(2027, 3, 9, 8, 0)

        // Overlap blocked
        val overlapErrors = OutdoorDutyManagementPolicy.validateRequestForm(
            input = OutdoorDutyRequestFormInput(
                dutyDateIso = "2027-03-10",
                endDateIso = "2027-03-10",
                plannedStartLocal = "11:00",
                plannedEndLocal = "15:00",
                destination = "Clinic A",
                purpose = "Health camp",
                workDescription = "Outreach visit",
            ),
            employee = activeEmp,
            actorUid = "uid_emp_1",
            policy = basePolicy,
            existingRequests = existing,
            nowDateTime = now,
        )
        assertTrue(overlapErrors.any { it.contains("overlaps", ignoreCase = true) })

        // Emergency reason required
        val emergencyErrors = OutdoorDutyManagementPolicy.validateRequestForm(
            input = OutdoorDutyRequestFormInput(
                dutyDateIso = "2027-03-12",
                endDateIso = "2027-03-12",
                plannedStartLocal = "09:00",
                plannedEndLocal = "12:00",
                destination = "Clinic B",
                purpose = "Urgent call",
                workDescription = "Emergency field visit",
                isEmergency = true,
                emergencyReason = "",
            ),
            employee = activeEmp,
            actorUid = "uid_emp_1",
            policy = basePolicy,
            existingRequests = existing,
            nowDateTime = now,
        )
        assertTrue(emergencyErrors.any { it.contains("Emergency reason", ignoreCase = true) })

        // Backdated blocked
        val backdatedErrors = OutdoorDutyManagementPolicy.validateRequestForm(
            input = OutdoorDutyRequestFormInput(
                dutyDateIso = "2027-03-01",
                endDateIso = "2027-03-01",
                plannedStartLocal = "09:00",
                plannedEndLocal = "12:00",
                destination = "Clinic C",
                purpose = "Missed entry",
                workDescription = "Previous visit",
            ),
            employee = activeEmp,
            actorUid = "uid_emp_1",
            policy = basePolicy,
            existingRequests = existing,
            nowDateTime = now,
        )
        assertTrue(backdatedErrors.any { it.contains("Backdated", ignoreCase = true) })

        // Inactive employee blocked
        val inactiveErrors = OutdoorDutyManagementPolicy.validateRequestForm(
            input = OutdoorDutyRequestFormInput(
                dutyDateIso = "2027-03-12",
                endDateIso = "2027-03-12",
                plannedStartLocal = "09:00",
                plannedEndLocal = "12:00",
                destination = "Clinic D",
                purpose = "Visit",
                workDescription = "Routine visit",
            ),
            employee = activeEmp.copy(active = false, employmentStatus = "RESIGNED"),
            actorUid = "uid_emp_1",
            policy = basePolicy,
            existingRequests = emptyList(),
            nowDateTime = now,
        )
        assertTrue(inactiveErrors.any { it.contains("active employees", ignoreCase = true) })
    }

    @Test
    fun overnightDuration_andApprovalSoDChecks() {
        val mins = OutdoorDutyManagementPolicy.computeDurationMinutes("2027-04-01", "22:00", "2027-04-02", "06:00")
        assertEquals(480, mins)
        assertTrue(OutdoorDutyManagementPolicy.isOvernight("2027-04-01", "2027-04-02"))

        val req = OutdoorDutyRequest(
            id = "od_sod",
            employeeId = "emp_1",
            employeeUserId = "uid_emp_1",
            submittedByUid = "uid_emp_1",
            status = OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION.name,
        )
        assertNotNull(OutdoorDutyManagementPolicy.canActorVerifyOrApprove(req, "uid_emp_1", isAdmin = true, hasApprovalPerm = true, policy = basePolicy))
        assertNull(OutdoorDutyManagementPolicy.canActorVerifyOrApprove(req, "uid_hr_2", isAdmin = false, hasApprovalPerm = true, policy = basePolicy))
        assertNotNull(OutdoorDutyManagementPolicy.validateRejection(req, "uid_hr_2", "no"))
        assertNull(OutdoorDutyManagementPolicy.validateRejection(req, "uid_hr_2", "Insufficient justification."))
    }

    @Test
    fun startEndDutyGuards_andGpsDeviationAndMockDetection() {
        val approved = OutdoorDutyRequest(
            id = "od_chk",
            employeeId = "emp_1",
            employeeUserId = "uid_emp_1",
            status = OutdoorDutyWorkflowStatus.APPROVED.name,
            expectedLatitude = 18.5204,
            expectedLongitude = 73.8567,
            dutyDateIso = "2027-04-10",
            endDateIso = "2027-04-10",
            plannedStartLocal = "09:00",
            plannedEndLocal = "17:00",
        )
        // Cannot end before start
        assertNotNull(OutdoorDutyManagementPolicy.canEndDuty(approved, "uid_emp_1"))
        assertNull(OutdoorDutyManagementPolicy.canStartDuty(approved, "uid_emp_1"))
        // Cannot start twice
        val started = approved.copy(status = "IN_PROGRESS", actualStartTime = Timestamp.now())
        assertNotNull(OutdoorDutyManagementPolicy.canStartDuty(started, "uid_emp_1"))
        assertNull(OutdoorDutyManagementPolicy.canEndDuty(started, "uid_emp_1"))

        val nowMs = 1_800_000_000_000L
        val hospLoc = listOf(AttendanceLocationConfig(id = "l1", latitude = 18.5204, longitude = 73.8567, geofenceRadiusMeters = 100, active = true))

        // Mock location blocked
        val mockEval = OutdoorDutyManagementPolicy.evaluateDutyCheckpointLocation(
            reading = LocationReading(18.5204, 73.8567, 10f, nowMs - 2000L, isMockLocation = true),
            request = approved,
            policy = basePolicy,
            hospitalLocations = hospLoc,
            nowEpochMs = nowMs,
            isEndCheckpoint = false,
        )
        assertFalse(mockEval.isValid)
        assertTrue(mockEval.riskFlags.contains("MOCK_LOCATION_DETECTED"))

        // Excessive destination deviation blocked
        val farEval = OutdoorDutyManagementPolicy.evaluateDutyCheckpointLocation(
            reading = LocationReading(18.6204, 73.9567, 15f, nowMs - 2000L, isMockLocation = false),
            request = approved,
            policy = basePolicy,
            hospitalLocations = hospLoc,
            nowEpochMs = nowMs,
            isEndCheckpoint = false,
        )
        assertFalse(farEval.isValid)
        assertTrue(farEval.riskFlags.contains("DESTINATION_DEVIATION"))

        // Valid reading succeeds
        val okEval = OutdoorDutyManagementPolicy.evaluateDutyCheckpointLocation(
            reading = LocationReading(18.5205, 73.8568, 12f, nowMs - 2000L, isMockLocation = false),
            request = approved,
            policy = basePolicy,
            hospitalLocations = hospLoc,
            nowEpochMs = nowMs,
            isEndCheckpoint = false,
        )
        assertTrue(okEval.isValid)

        // Missing End Duty flagged INCOMPLETE after 2h grace
        val incomplete = OutdoorDutyManagementPolicy.effectiveCompletionStatus(
            started,
            LocalDateTime.of(2027, 4, 10, 20, 0),
        )
        assertEquals(OutdoorDutyCompletionStatus.INCOMPLETE, incomplete)
    }

    @Test
    fun impactAssessment_andAttendanceOtDoubleCountGuards() {
        val assessment = OutdoorDutyManagementPolicy.assessScheduleImpacts(
            employee = activeEmp,
            startDateIso = "2027-01-26",
            endDateIso = "2027-01-26",
            leaveApplications = listOf(
                LeaveApplication(
                    id = "lv1", employeeId = "emp_1", leaveTypeName = "Casual Leave",
                    fromDate = "2027-01-26", toDate = "2027-01-26", requestStatus = "APPROVED",
                ),
            ),
            resolvedHolidays = emptyList(),
            holidayRecords = listOf(HolidayRecord(id = "h1", name = "Republic Day", dateIso = "2027-01-26", status = "ACTIVE")),
            weeklyOffPolicies = listOf(WeeklyOffPolicy(id = "w1", name = "Tuesday Off", weeklyOffDays = listOf("TUESDAY"), status = "ACTIVE")),
            rotationPatterns = emptyList(),
            weeklyOffExceptions = emptyList(),
            shiftAssignments = listOf(ShiftAssignment(id = "s1", employeeId = "emp_1", shiftId = "sh1", shiftName = "Morning", startTimeLocal = "08:00", endTimeLocal = "16:00", startDateIso = "2027-01-01", endDateIso = "2027-01-31", status = "ACTIVE")),
            shortageAlerts = listOf(StaffShortageAlert(id = "a1", departmentId = "dept_med", departmentName = "Medicine", shiftId = "sh1", dutyDateIso = "2027-01-26", shortageCount = 2)),
        )
        assertTrue(assessment.hasLeaveConflict)
        assertTrue(assessment.hasHolidayConflict)
        assertTrue(assessment.hasWeeklyOffConflict)
        assertNotNull(assessment.rosterConflictWarning)
        assertNotNull(assessment.shortageImpactWarning)

        val approvedOnly = OutdoorDutyRequest(id = "od_a", status = "APPROVED")
        assertFalse(OutdoorDutyManagementPolicy.canCountTowardAttendance(approvedOnly, false, basePolicy))
        assertFalse(OutdoorDutyManagementPolicy.canLinkToOvertime(approvedOnly, hasSeparatelyApprovedOt = false))

        val completed = OutdoorDutyRequest(id = "od_c", status = "COMPLETED")
        assertFalse(OutdoorDutyManagementPolicy.canCountTowardAttendance(completed, hasExistingHospitalAttendance = true, policy = basePolicy.copy(attendanceRule = "COUNT_AS_OUTDOOR_DUTY_ON_COMPLETION")))
        assertTrue(OutdoorDutyManagementPolicy.canLinkToOvertime(completed, hasSeparatelyApprovedOt = true))
    }

    @Test
    fun reportsAndCsvSanitization_coverAll9Types() {
        val sample = listOf(
            OutdoorDutyRequest(
                id = "od_r1", employeeId = "emp_1", employeeName = "=EVIL", departmentName = "Medicine",
                dutyDateIso = "2027-03-05", endDateIso = "2027-03-05", destination = "Rural Clinic",
                status = "COMPLETED", plannedDurationMinutes = 240, actualDurationMinutes = 250,
                actualStartTime = Timestamp.now(), actualEndTime = Timestamp.now(),
                mockLocationDetected = true, riskFlags = listOf("MOCK_LOCATION_DETECTED"),
            ),
        )
        OutdoorDutyReportType.entries.forEach { rt ->
            val rows = OutdoorDutyManagementPolicy.buildReport(rt, sample)
            assertTrue("Expected rows for $rt", rows.isNotEmpty())
        }
        val csv = OutdoorDutyManagementPolicy.buildCsv(
            OutdoorDutyReportType.EMPLOYEE_WISE,
            OutdoorDutyManagementPolicy.buildReport(OutdoorDutyReportType.EMPLOYEE_WISE, sample),
        )
        assertTrue(csv.contains("'=EVIL"))
    }

    @Test
    fun employeeAndAdminComposeScreens_renderTabsAndMetrics() {
        var empTab = OutdoorDutyEmployeeTab.DASHBOARD
        composeRule.setContent {
            MedStaffTheme {
                EmployeeOutdoorDutyScreen(
                    state = OutdoorDutyUiState(
                        employeeTab = empTab,
                        requests = listOf(
                            OutdoorDutyRequest(
                                id = "od_ui_1", destination = "District Hospital",
                                purpose = "Medical audit", dutyDateIso = "2027-03-10",
                                status = "PENDING_HR_VERIFICATION",
                            ),
                        ),
                    ),
                    onSelectTab = { empTab = it },
                    onUpdateForm = {},
                    onCaptureGps = {},
                    onCaptureSelfie = { _, _ -> },
                    onSubmitRequest = {},
                    onStartDuty = {},
                    onEndDuty = {},
                    onCancelRequest = { _, _ -> },
                    onOpenHistory = {},
                    onDismissHistory = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("od_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("od_emp_tab_new_request").performScrollTo().performClick()
        assertEquals(OutdoorDutyEmployeeTab.NEW_REQUEST, empTab)
    }

    @Test
    fun adminComposeScreen_switchesToReportsTab() {
        var wsTab = OutdoorDutyWorkspaceTab.REQUESTS
        composeRule.setContent {
            MedStaffTheme {
                AdminOutdoorDutyDashboardScreen(
                    state = OutdoorDutyUiState(
                        workspaceTab = wsTab,
                        access = OutdoorDutyCallerAccess(isAdmin = true, canManagePolicies = true, canApprove = true, canViewReports = true),
                        filter = OutdoorDutyDashboardFilter(),
                    ),
                    onSelectTab = { wsTab = it },
                    onUpdateFilter = {},
                    onUpdatePolicyForm = {},
                    onSavePolicy = {},
                    onSelectReportType = {},
                    onExportCsv = {},
                    onDismissCsv = {},
                    onHrVerify = { _, _ -> },
                    onAdminApprove = { _, _ -> },
                    onReject = { _, _ -> },
                    onMarkIncomplete = {},
                    onOpenHistory = {},
                    onDismissHistory = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("od_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("od_admin_tab_reports").performScrollTo().performClick()
        assertEquals(OutdoorDutyWorkspaceTab.REPORTS, wsTab)
    }
}
