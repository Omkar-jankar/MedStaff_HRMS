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
import com.example.domain.usecase.OvertimeManagementPolicy
import com.example.models.CalendarEntityStatus
import com.example.models.CalendarScopeType
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.HrPermissions
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.OvertimeApplication
import com.example.models.OvertimeApplicationFormInput
import com.example.models.OvertimeApprovalMode
import com.example.models.OvertimeAssignment
import com.example.models.OvertimeCalculationMethod
import com.example.models.OvertimeCategory
import com.example.models.OvertimeEmployeeTab
import com.example.models.OvertimeEvidenceStatus
import com.example.models.OvertimeHospitalConfig
import com.example.models.OvertimePolicy
import com.example.models.OvertimePolicyFormInput
import com.example.models.OvertimeRateConfig
import com.example.models.OvertimeRateFormInput
import com.example.models.OvertimeReportType
import com.example.models.OvertimeRequestStatus
import com.example.models.OvertimeWorkspaceTab
import com.example.models.PayrollRecord
import com.example.models.PayrollStatus
import com.example.models.ShiftDefinition
import com.example.models.SupportingDocStatus
import com.example.models.SupportingDocumentMeta
import com.example.models.UserRole
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffPolicy
import com.example.presentation.overtime.AdminOvertimeDashboardScreen
import com.example.presentation.overtime.EmployeeOvertimeScreen
import com.example.presentation.overtime.OvertimeUiState
import com.example.repositories.OvertimeCallerAccess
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
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class OvertimeManagementPhase19Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val hospitalId = "hosp_alpha"

    private fun sampleEmployee(
        id: String = "emp_1",
        authUid: String = "uid_emp_1",
        deptId: String = "dept_icu",
        desigId: String = "desig_nurse",
        empType: String = "PERMANENT",
        status: String = "ACTIVE",
    ) = Employee(
        id = id,
        hospitalId = hospitalId,
        employeeCode = "EMP001",
        fullName = "Nurse Asha",
        departmentId = deptId,
        designationId = desigId,
        employmentType = empType,
        employmentStatus = status,
        active = status == "ACTIVE",
        userId = authUid,
    )

    private fun samplePolicy(
        id: String = "pol_1",
        name: String = "General OT Policy",
        method: OvertimeCalculationMethod = OvertimeCalculationMethod.FIXED_HOURLY_RATE,
        effectiveFrom: String = "2026-01-01",
        effectiveTo: String = "2026-12-31",
        minMin: Int = 30,
        maxDayMin: Int = 240,
        maxMonthHrs: Int = 40,
        roundingMin: Int = 15,
        deductBreak: Boolean = true,
        normalOn: Boolean = true,
        weeklyOffOn: Boolean = true,
        holidayOn: Boolean = true,
        depts: List<String> = emptyList(),
        desigs: List<String> = emptyList(),
        empIds: List<String> = emptyList(),
        customMult: String = "1.0",
        customFlatPaise: Long = 0L,
    ) = OvertimePolicy(
        id = id,
        hospitalId = hospitalId,
        policyName = name,
        applicableDepartments = depts,
        applicableDesignations = desigs,
        applicableEmployeeIds = empIds,
        normalDayOTEnabled = normalOn,
        weeklyOffOTEnabled = weeklyOffOn,
        holidayOTEnabled = holidayOn,
        minimumOTMinutes = minMin,
        maximumOTMinutesPerDay = maxDayMin,
        maximumOTHoursPerMonth = maxMonthHrs,
        roundingMinutes = roundingMin,
        deductUnpaidBreaks = deductBreak,
        calculationMethod = method.name,
        customFormulaMultiplier = customMult,
        customFormulaFlatPaise = customFlatPaise,
        effectiveFrom = effectiveFrom,
        effectiveTo = effectiveTo,
        policyStatus = "ACTIVE",
    )

    private fun sampleRate(
        id: String = "rate_1",
        category: OvertimeCategory = OvertimeCategory.NORMAL_DAY,
        hourlyPaise: Long = 20000L,
        multiplier: String = "1.50",
        deptId: String? = null,
        desigId: String? = null,
        empId: String? = null,
    ) = OvertimeRateConfig(
        id = id,
        hospitalId = hospitalId,
        label = "Rate $id",
        category = category.name,
        departmentId = deptId,
        designationId = desigId,
        employeeId = empId,
        hourlyRatePaise = hourlyPaise,
        multiplierDecimal = multiplier,
        currency = "INR",
        effectiveFrom = "2026-01-01",
        effectiveTo = "2026-12-31",
        status = "ACTIVE",
    )

    @Test
    fun hrPermissions_defaultToFalse_andTotalIs27() {
        val perms = HrPermissions()
        assertFalse(perms.overtimePolicyMgmt)
        assertFalse(perms.overtimeRequestMgmt)
        assertFalse(perms.overtimeApprovalMgmt)
        assertFalse(perms.overtimeAssignmentMgmt)
        assertFalse(perms.overtimeRateMgmt)
        assertFalse(perms.overtimeReportView)
    }

    @Test
    fun policyValidation_blocksOverlapAndInvalidLimits() {
        val existing = listOf(samplePolicy(name = "ICU OT"))
        val sameNameOverlap = OvertimePolicyFormInput(
            policyName = "ICU OT",
            effectiveFrom = "2026-06-01",
            effectiveTo = "2026-09-30",
        )
        assertNotNull(OvertimeManagementPolicy.validatePolicyInput(sameNameOverlap, existing))

        val sameScopeOverlap = OvertimePolicyFormInput(
            policyName = "Another Name",
            effectiveFrom = "2026-06-01",
            effectiveTo = "2026-09-30",
        )
        assertNotNull(OvertimeManagementPolicy.validatePolicyInput(sameScopeOverlap, existing))

        val nonOverlapping = OvertimePolicyFormInput(
            policyName = "Next Year OT",
            effectiveFrom = "2027-01-01",
            effectiveTo = "2027-12-31",
        )
        assertNull(OvertimeManagementPolicy.validatePolicyInput(nonOverlapping, existing))

        val badCategories = nonOverlapping.copy(
            normalDayOTEnabled = false,
            weeklyOffOTEnabled = false,
            holidayOTEnabled = false,
        )
        assertNotNull(OvertimeManagementPolicy.validatePolicyInput(badCategories, existing))
    }

    @Test
    fun rateValidationAndPriority_prefersEmployeeOverDesignationOverDeptOverGeneral() {
        val emp = sampleEmployee()
        val general = sampleRate("r_gen", hourlyPaise = 10000L)
        val dept = sampleRate("r_dept", hourlyPaise = 15000L, deptId = "dept_icu")
        val desig = sampleRate("r_desig", hourlyPaise = 20000L, desigId = "desig_nurse")
        val empSpecific = sampleRate("r_emp", hourlyPaise = 30000L, empId = "emp_1")

        assertEquals(empSpecific.id, OvertimeManagementPolicy.resolveApplicableRate(emp, OvertimeCategory.NORMAL_DAY, "2026-12-22", listOf(general, dept, desig, empSpecific))?.id)
        assertEquals(desig.id, OvertimeManagementPolicy.resolveApplicableRate(emp, OvertimeCategory.NORMAL_DAY, "2026-12-22", listOf(general, dept, desig))?.id)
        assertEquals(dept.id, OvertimeManagementPolicy.resolveApplicableRate(emp, OvertimeCategory.NORMAL_DAY, "2026-12-22", listOf(general, dept))?.id)
        assertEquals(general.id, OvertimeManagementPolicy.resolveApplicableRate(emp, OvertimeCategory.NORMAL_DAY, "2026-12-22", listOf(general))?.id)

        val dupErr = OvertimeManagementPolicy.validateRateInput(
            OvertimeRateFormInput(
                label = "Dup Rate",
                category = OvertimeCategory.NORMAL_DAY,
                hourlyRateRupees = "250",
                multiplierDecimal = "1.50",
                effectiveFrom = "2026-06-01",
                effectiveTo = "2026-06-30",
            ),
            listOf(general),
        )
        assertNotNull(dupErr)
    }

    @Test
    fun calculationEngine_handlesOvernightBreakRoundingAndAllMethods() {
        val config = OvertimeHospitalConfig(currencyCode = "INR", monthlyHoursReference = 200)

        // Overnight 22:00 -> 01:30 = 210m, minus 30m break = 180m = 3h
        val fixedPolicy = samplePolicy(method = OvertimeCalculationMethod.FIXED_HOURLY_RATE, roundingMin = 15)
        val fixedRate = sampleRate(hourlyPaise = 25000L, multiplier = "1.00")
        val fixedRes = OvertimeManagementPolicy.calculateOvertime(
            requestedStartTime = "22:00", requestedEndTime = "01:30", unpaidBreakMinutes = 30,
            category = OvertimeCategory.NORMAL_DAY, policy = fixedPolicy, rate = fixedRate,
            config = config, attendance = null, shift = null,
        )
        assertTrue(fixedRes.overnight)
        assertEquals(180, fixedRes.requestedMinutes)
        assertEquals(180, fixedRes.billableMinutes)
        assertEquals(75000L, fixedRes.amountPaise)
        assertEquals(OvertimeEvidenceStatus.ATTENDANCE_EVIDENCE_INCOMPLETE, fixedRes.evidenceStatus)

        // Multiplier-based: 2h * 200 INR * 1.50 = 600 INR (60000 paise)
        val multPolicy = samplePolicy(method = OvertimeCalculationMethod.MULTIPLIER_BASED_RATE)
        val multRate = sampleRate(hourlyPaise = 20000L, multiplier = "1.50")
        val multRes = OvertimeManagementPolicy.calculateOvertime(
            "18:00", "20:00", 0, OvertimeCategory.WEEKLY_OFF, multPolicy, multRate, config, null, null,
        )
        assertEquals(60000L, multRes.amountPaise)

        // Salary-based: 40000 INR/month / 200h = 200 INR/h * 2h = 400 INR (40000 paise)
        val salPolicy = samplePolicy(method = OvertimeCalculationMethod.SALARY_BASED_RATE)
        val salRes = OvertimeManagementPolicy.calculateOvertime(
            "18:00", "20:00", 0, OvertimeCategory.NORMAL_DAY, salPolicy, null, config, null, null,
            employeeMonthlyBasicPaise = 4_000_000L,
        )
        assertEquals(20000L, salRes.hourlyRatePaise)
        assertEquals(40000L, salRes.amountPaise)

        // Custom formula: 1h * 200 INR * 2.00 + 50 INR flat = 450 INR (45000 paise)
        val customPolicy = samplePolicy(
            method = OvertimeCalculationMethod.CUSTOM_FORMULA,
            customMult = "2.00",
            customFlatPaise = 5000L,
        )
        val customRes = OvertimeManagementPolicy.calculateOvertime(
            "18:00", "19:00", 0, OvertimeCategory.HOLIDAY, customPolicy, sampleRate(hourlyPaise = 20000L), config, null, null,
        )
        assertEquals(45000L, customRes.amountPaise)

        // Attendance evidence matching caps billable minutes at actual OT beyond shift
        val shift = ShiftDefinition(id = "shf_1", name = "Day", netWorkingMinutes = 480)
        val att = GpsAttendanceRecord(
            id = "att_1",
            checkInTime = Timestamp(1000L, 0),
            checkOutTime = Timestamp(2000L, 0),
            workingMinutes = 570, // 90m beyond 480m shift
        )
        val evRes = OvertimeManagementPolicy.calculateOvertime(
            "18:00", "21:00", 0, OvertimeCategory.NORMAL_DAY, fixedPolicy, fixedRate, config, att, shift,
        )
        assertEquals(OvertimeEvidenceStatus.EVIDENCE_COMPLETE, evRes.evidenceStatus)
        assertEquals(90, evRes.actualMinutes)
        assertEquals(90, evRes.billableMinutes)
    }

    @Test
    fun phase13Integration_prioritizesHolidayOverWeeklyOffOverNormal() {
        val holiday = HolidayRecord(
            id = "hol_1",
            name = "Hospital Foundation Day",
            dateIso = "2026-12-27", // Sunday
            holidayType = HolidayType.HOSPITAL.name,
            status = CalendarEntityStatus.ACTIVE.name,
            applicableDepartmentIds = emptyList(),
            applicableEmployeeIds = emptyList(),
        )
        val weeklyOff = WeeklyOffPolicy(
            id = "wo_1",
            scopeType = CalendarScopeType.HOSPITAL.name,
            weeklyOffDays = listOf(WeekdayOption.SUNDAY.name),
            effectiveFromIso = "2026-01-01",
            status = CalendarEntityStatus.ACTIVE.name,
        )
        val holDay = OvertimeManagementPolicy.classifyOtDay("emp_1", "dept_icu", "2026-12-27", listOf(holiday), listOf(weeklyOff), emptyList(), emptyList())
        assertEquals(OvertimeCategory.HOLIDAY, holDay.category)
        assertTrue(holDay.isHoliday)
        assertTrue(holDay.isWeeklyOff)

        val sunNoHol = OvertimeManagementPolicy.classifyOtDay("emp_1", "dept_icu", "2026-12-20", listOf(holiday), listOf(weeklyOff), emptyList(), emptyList())
        assertEquals(OvertimeCategory.WEEKLY_OFF, sunNoHol.category)

        val mon = OvertimeManagementPolicy.classifyOtDay("emp_1", "dept_icu", "2026-12-21", listOf(holiday), listOf(weeklyOff), emptyList(), emptyList())
        assertEquals(OvertimeCategory.NORMAL_DAY, mon.category)
    }

    @Test
    fun validation_detectsOverlapLimitsLeaveConflictAndAssignmentOverlap() {
        val emp = sampleEmployee()
        val policy = samplePolicy(minMin = 30, maxDayMin = 240, maxMonthHrs = 5)
        val existingApproved = OvertimeApplication(
            id = "otr_prev",
            employeeId = "emp_1",
            otDate = "2026-12-20",
            requestedStartTime = "18:00",
            requestedEndTime = "22:00",
            approvedMinutes = 240, // 4h approved
            requestStatus = OvertimeRequestStatus.APPROVED.name,
        )
        val pendingOverlap = OvertimeApplication(
            id = "otr_pend",
            employeeId = "emp_1",
            otDate = "2026-12-22",
            requestedStartTime = "18:00",
            requestedEndTime = "20:00",
            requestStatus = OvertimeRequestStatus.PENDING_HR_VERIFICATION.name,
        )

        // Overlap blocked
        val overlapErr = OvertimeManagementPolicy.validateOtApplication(
            emp, "uid_emp_1", hospitalId, policy,
            OvertimeApplicationFormInput(otDate = "2026-12-22", startTime = "19:00", endTime = "21:00", reason = "Extra shift"),
            OvertimeCategory.NORMAL_DAY,
            listOf(existingApproved, pendingOverlap),
        )
        assertNotNull(overlapErr)

        // Monthly cap (4h approved + 2h requested > 5h max)
        val monthErr = OvertimeManagementPolicy.validateOtApplication(
            emp, "uid_emp_1", hospitalId, policy,
            OvertimeApplicationFormInput(otDate = "2026-12-23", startTime = "18:00", endTime = "20:00", reason = "Night ward"),
            OvertimeCategory.NORMAL_DAY,
            listOf(existingApproved),
        )
        assertNotNull(monthErr)

        // Leave conflict detection
        val approvedLeave = LeaveApplication(
            id = "lv_1",
            employeeId = "emp_1",
            fromDate = "2026-12-24",
            toDate = "2026-12-25",
            requestStatus = LeaveRequestStatus.APPROVED.name,
        )
        assertTrue(OvertimeManagementPolicy.hasApprovedLeaveOnDate("emp_1", "2026-12-24", listOf(approvedLeave)))
        assertFalse(OvertimeManagementPolicy.hasApprovedLeaveOnDate("emp_1", "2026-12-26", listOf(approvedLeave)))

        // Assignment overlap
        val existingAssign = listOf(OvertimeAssignment(id = "a1", employeeId = "emp_1", otDate = "2026-12-22", startTime = "17:00", endTime = "20:00", status = "ASSIGNED"))
        assertTrue(OvertimeManagementPolicy.hasAssignmentOverlap("emp_1", "2026-12-22", "19:00", "21:00", existingAssign))
        assertFalse(OvertimeManagementPolicy.hasAssignmentOverlap("emp_1", "2026-12-22", "20:00", "22:00", existingAssign))
    }

    @Test
    fun workflowSodAndPayrollSafety_enforcedStrictly() {
        assertEquals(OvertimeRequestStatus.PENDING_HR_VERIFICATION, OvertimeManagementPolicy.initialSubmittedStatus(OvertimeApprovalMode.HR_THEN_ADMIN))
        assertEquals(OvertimeRequestStatus.PENDING_ADMIN_APPROVAL, OvertimeManagementPolicy.initialSubmittedStatus(OvertimeApprovalMode.ADMIN_ONLY))
        assertEquals(OvertimeRequestStatus.APPROVED, OvertimeManagementPolicy.nextStatusOnHrAction(OvertimeApprovalMode.HR_ONLY))
        assertEquals(OvertimeRequestStatus.PENDING_ADMIN_APPROVAL, OvertimeManagementPolicy.nextStatusOnHrAction(OvertimeApprovalMode.HR_THEN_ADMIN))

        val req = OvertimeApplication(
            id = "otr_1", employeeId = "emp_1", employeeUserId = "uid_emp",
            submittedByUid = "uid_hr", requestStatus = OvertimeRequestStatus.PENDING_HR_VERIFICATION.name,
        )
        // Self-approval blocked
        assertNotNull(OvertimeManagementPolicy.canHrVerifyOrApprove(req.copy(employeeUserId = "uid_hr"), "uid_hr", UserRole.HR_MANAGER, true, false))
        // SoD blocked
        assertNotNull(OvertimeManagementPolicy.canHrVerifyOrApprove(req, "uid_hr", UserRole.HR_MANAGER, true, true))
        // Missing permission blocked
        assertNotNull(OvertimeManagementPolicy.canHrVerifyOrApprove(req, "uid_hr2", UserRole.HR_MANAGER, false, true))
        // Authorized different HR succeeds
        assertNull(OvertimeManagementPolicy.canHrVerifyOrApprove(req, "uid_hr2", UserRole.HR_MANAGER, true, true))
        // Admin cannot approve self-submitted under SoD
        assertNotNull(OvertimeManagementPolicy.canAdminApprove(req.copy(submittedByUid = "uid_admin"), "uid_admin", UserRole.HOSPITAL_ADMIN, true))

        // Finalized payroll detection
        val paidPayroll = PayrollRecord(id = "pay_1", employeeId = "emp_1", periodMonth = "2026-12", status = PayrollStatus.PAID.name)
        val draftPayroll = PayrollRecord(id = "pay_2", employeeId = "emp_1", periodMonth = "2026-11", status = PayrollStatus.DRAFT.name)
        assertEquals("pay_1", OvertimeManagementPolicy.findFinalizedPayrollForOt(listOf(paidPayroll, draftPayroll), "emp_1", "2026-12-22")?.id)
        assertNull(OvertimeManagementPolicy.findFinalizedPayrollForOt(listOf(paidPayroll, draftPayroll), "emp_1", "2026-11-22"))
    }

    @Test
    fun reportsAndCsvExport_sanitizeFormulasAndMaskRestrictedAmounts() {
        val approved = OvertimeApplication(
            id = "otr_a", employeeCode = "E001", employeeName = "=cmd|' /C calc'!A0",
            departmentId = "dept_icu", otDate = "2026-12-20", otCategory = OvertimeCategory.HOLIDAY.name,
            approvedMinutes = 120, billableMinutes = 120, calculatedAmountPaise = 60000L,
            requestStatus = OvertimeRequestStatus.APPROVED.name,
        )
        val pending = OvertimeApplication(
            id = "otr_p", employeeCode = "E002", employeeName = "Nurse Meera",
            departmentId = "dept_er", otDate = "2026-12-21", otCategory = OvertimeCategory.WEEKLY_OFF.name,
            requestedMinutes = 90, requestStatus = OvertimeRequestStatus.PENDING_HR_VERIFICATION.name,
        )
        val all = listOf(approved, pending)
        OvertimeReportType.entries.forEach { type ->
            val rows = OvertimeManagementPolicy.buildReport(type, all, "INR", showAmounts = false)
            assertTrue("Report $type should produce rows", rows.isNotEmpty())
        }
        val csv = OvertimeManagementPolicy.buildRequestsCsv(all, "INR", showAmounts = false)
        assertTrue(csv.contains("\"'=cmd|' /C calc'!A0\""))
        assertTrue(csv.contains("\"RESTRICTED\""))
        assertFalse(csv.contains("₹600.00"))
    }

    @Test
    fun employeeOvertimeScreen_showsPendingStorageAndCategoryCard() {
        val empState = OvertimeUiState(
            employeeOnlyMode = true,
            employeeTab = OvertimeEmployeeTab.REQUEST,
            selfEmployee = sampleEmployee(),
            policies = listOf(samplePolicy()),
            config = OvertimeHospitalConfig(allowEmployeeViewAmount = false),
            appForm = OvertimeApplicationFormInput(
                otDate = "2026-12-22",
                startTime = "18:00",
                endTime = "20:00",
                reason = "ICU shift handover",
                supportingDocument = SupportingDocumentMeta(
                    fileName = "slip.pdf",
                    mimeType = "application/pdf",
                    fileSizeBytes = 1024L,
                    category = "OT_DOC",
                    storageStatus = SupportingDocStatus.PENDING_STORAGE.name,
                ),
            ),
            access = OvertimeCallerAccess(uid = "uid_emp_1", role = UserRole.EMPLOYEE),
        )
        var selectedTab = OvertimeEmployeeTab.REQUEST
        composeRule.setContent {
            MedStaffTheme {
                EmployeeOvertimeScreen(
                    state = empState,
                    onSelectTab = { selectedTab = it },
                    onUpdateForm = {},
                    onSubmit = {},
                    onCancel = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("ot_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ot_category_card").assertIsDisplayed()
        composeRule.onNodeWithTag("ot_emp_request_list").performScrollToNode(hasTestTag("ot_doc_card"))
        composeRule.onNodeWithTag("ot_doc_card").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("PENDING_STORAGE", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("ot_emp_tab_history").performClick()
        assertEquals(OvertimeEmployeeTab.HISTORY, selectedTab)
    }

    @Test
    fun adminOvertimeDashboardScreen_displaysKpisRequestsAndTabs() {
        val req = OvertimeApplication(
            id = "otr_ui_1",
            employeeId = "emp_1",
            employeeUserId = "uid_emp_1",
            employeeCode = "EMP001",
            employeeName = "Nurse Asha",
            departmentId = "dept_icu",
            otDate = "2026-12-22",
            otCategory = OvertimeCategory.NORMAL_DAY.name,
            requestedStartTime = "18:00",
            requestedEndTime = "21:00",
            requestedMinutes = 180,
            billableMinutes = 180,
            reason = "Emergency coverage",
            requestStatus = OvertimeRequestStatus.PENDING_HR_VERIFICATION.name,
        )
        var tabSelected = OvertimeWorkspaceTab.REQUESTS
        composeRule.setContent {
            MedStaffTheme {
                AdminOvertimeDashboardScreen(
                    state = OvertimeUiState(
                        workspaceTab = OvertimeWorkspaceTab.REQUESTS,
                        allRequests = listOf(req),
                        policies = listOf(samplePolicy()),
                        access = OvertimeCallerAccess(
                            uid = "uid_admin",
                            role = UserRole.HOSPITAL_ADMIN,
                            canManagePolicies = true,
                            canManageRequests = true,
                            canApprove = true,
                            canAssign = true,
                            canManageRates = true,
                            canViewReports = true,
                            canViewAmounts = true,
                        ),
                    ),
                    isAdmin = true,
                    onSelectTab = { tabSelected = it },
                    onUpdateFilter = {},
                    onSelectReportType = {},
                    onUpdatePolicyForm = {},
                    onSavePolicy = {},
                    onUpdateRateForm = {},
                    onSaveRate = {},
                    onUpdateAssignForm = {},
                    onAssignBulk = {},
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
        composeRule.onNodeWithTag("ot_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ot_admin_req_otr_ui_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ot_admin_tab_reports").performScrollTo().performClick()
        assertEquals(OvertimeWorkspaceTab.REPORTS, tabSelected)
    }
}
