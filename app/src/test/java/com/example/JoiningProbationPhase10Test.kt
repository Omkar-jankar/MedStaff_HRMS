package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.core.UiState
import com.example.domain.usecase.JoiningProbationPolicy
import com.example.models.Department
import com.example.models.EmploymentType
import com.example.models.HrPermissions
import com.example.models.JoiningProbationDashboardStats
import com.example.models.JoiningRecord
import com.example.models.JoiningReportFilter
import com.example.models.JoiningStatus
import com.example.models.MonthlyJoiningProbationSummary
import com.example.models.ProbationConfirmationEntry
import com.example.models.ProbationConfirmationInput
import com.example.models.ProbationExtensionEntry
import com.example.models.ProbationExtensionInput
import com.example.models.ProbationPolicy
import com.example.models.ProbationRecord
import com.example.models.ProbationReviewEntry
import com.example.models.ProbationReviewInput
import com.example.models.ProbationReviewOutcome
import com.example.models.ProbationStatus
import com.example.models.UserRole
import com.example.presentation.joining.JoiningProbationDashboardScreen
import com.example.presentation.joining.JoiningProbationReportsScreen
import com.example.presentation.joining.ProbationDetailScreen
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JoiningProbationPhase10Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val defaultPolicy = ProbationPolicy(
        id = "default",
        hospitalId = "hosp_a",
        probationApplicable = true,
        defaultDurationMonths = 6,
        maxExtensionMonths = 6,
        maxExtensionCount = 2,
        reminderDaysBeforeConfirmation = 15,
        reviewRequiredBeforeConfirmation = true,
    )

    private fun sampleProbation(
        employeeId: String = "emp_1",
        startIso: String = "2024-01-31",
        expectedIso: String = "2024-07-31",
        status: ProbationStatus = ProbationStatus.IN_PROGRESS,
        extensionCount: Int = 0,
        totalExtensionMonths: Int = 0,
        finalConfirmIso: String? = null,
    ) = ProbationRecord(
        id = employeeId,
        hospitalId = "hosp_a",
        employeeId = employeeId,
        employeeCode = "EMP-001",
        employeeName = "Dr. Ananya Rao",
        departmentId = "dept_icu",
        designationId = "desig_mo",
        employmentType = EmploymentType.PERMANENT.name,
        probationStartDateIso = startIso,
        originalDurationMonths = 6,
        expectedConfirmationDateIso = expectedIso,
        currentExpectedConfirmationDateIso = expectedIso,
        status = status.name,
        extensionCount = extensionCount,
        currentExtensionMonths = totalExtensionMonths,
        totalExtensionMonths = totalExtensionMonths,
        finalConfirmationDateIso = finalConfirmIso,
    )

    @Test
    fun gregorianLeapYearAndMonthEndCalculationsAreExact() {
        assertEquals("2024-02-29", JoiningProbationPolicy.addMonthsIso("2024-01-31", 1))
        assertEquals("2023-02-28", JoiningProbationPolicy.addMonthsIso("2023-01-31", 1))
        assertEquals("2025-02-28", JoiningProbationPolicy.addMonthsIso("2024-02-29", 12))
        assertEquals("2028-02-29", JoiningProbationPolicy.addMonthsIso("2024-02-29", 48))
        assertEquals("2024-06-30", JoiningProbationPolicy.addMonthsIso("2024-05-31", 1))
        assertTrue(JoiningProbationPolicy.isLeapYear(2024))
        assertFalse(JoiningProbationPolicy.isLeapYear(2023))
        assertTrue(JoiningProbationPolicy.isLeapYear(2000))
        assertFalse(JoiningProbationPolicy.isLeapYear(1900))
        assertEquals(1L, JoiningProbationPolicy.daysBetweenIso("2024-02-28", "2024-02-29"))
        assertEquals(2L, JoiningProbationPolicy.daysBetweenIso("2024-02-28", "2024-03-01"))
    }

    @Test
    fun probationDueIsComputedWithoutAutoConfirmation() {
        val rec = sampleProbation(startIso = "2024-01-31", expectedIso = "2024-07-31", status = ProbationStatus.IN_PROGRESS)
        assertFalse(JoiningProbationPolicy.isConfirmationDue(rec, "2024-07-30"))
        assertTrue(JoiningProbationPolicy.isConfirmationDue(rec, "2024-07-31"))
        assertTrue(JoiningProbationPolicy.isConfirmationDue(rec, "2024-09-15"))
        // Record itself is NEVER auto-confirmed
        assertEquals(ProbationStatus.IN_PROGRESS, rec.parsedStatus())
        assertTrue(JoiningProbationPolicy.isReviewUpcoming(rec, defaultPolicy, "2024-07-20"))
        assertFalse(JoiningProbationPolicy.isReviewUpcoming(rec, defaultPolicy, "2024-07-01"))
        // Confirmed employee is never due again
        val confirmed = rec.copy(status = ProbationStatus.CONFIRMED.name)
        assertFalse(JoiningProbationPolicy.isConfirmationDue(confirmed, "2025-01-01"))
    }

    @Test
    fun probationPolicyValidationEnforcesBounds() {
        assertTrue(JoiningProbationPolicy.validateProbationPolicy(defaultPolicy).isValid)
        assertFalse(JoiningProbationPolicy.validateProbationPolicy(defaultPolicy.copy(defaultDurationMonths = 0)).isValid)
        assertFalse(JoiningProbationPolicy.validateProbationPolicy(defaultPolicy.copy(defaultDurationMonths = 40)).isValid)
        assertFalse(JoiningProbationPolicy.validateProbationPolicy(defaultPolicy.copy(maxExtensionMonths = 30)).isValid)
        assertFalse(JoiningProbationPolicy.validateProbationPolicy(defaultPolicy.copy(maxExtensionCount = 12)).isValid)
        assertFalse(JoiningProbationPolicy.validateProbationPolicy(defaultPolicy.copy(reminderDaysBeforeConfirmation = 0)).isValid)
    }

    @Test
    fun reviewAndConfirmationValidationEnforcesReviewRequirementAndBlocksDuplicate() {
        val rec = sampleProbation()
        val badReview = ProbationReviewInput("2024-13-01", ProbationReviewOutcome.RECOMMEND_CONFIRMATION, "Short", "")
        assertFalse(JoiningProbationPolicy.validateProbationReview(rec, badReview).isValid)
        val okReview = ProbationReviewInput("2024-07-20", ProbationReviewOutcome.RECOMMEND_CONFIRMATION, "Strong clinical work.", "")
        assertTrue(JoiningProbationPolicy.validateProbationReview(rec, okReview).isValid)

        val confirmInput = ProbationConfirmationInput("2024-07-31", "Confirmed after satisfactory review.")
        // Policy requires review -> blocked without review
        assertFalse(JoiningProbationPolicy.validateConfirmation(rec, defaultPolicy, confirmInput, hasCompletedReview = false).isValid)
        // Allowed once review exists
        assertTrue(JoiningProbationPolicy.validateConfirmation(rec, defaultPolicy, confirmInput, hasCompletedReview = true).isValid)
        // Allowed without review if policy does not require review
        assertTrue(
            JoiningProbationPolicy.validateConfirmation(
                rec,
                defaultPolicy.copy(reviewRequiredBeforeConfirmation = false),
                confirmInput,
                hasCompletedReview = false,
            ).isValid,
        )
        // Duplicate confirmation blocked
        val alreadyConfirmed = rec.copy(status = ProbationStatus.CONFIRMED.name)
        assertFalse(JoiningProbationPolicy.validateConfirmation(alreadyConfirmed, defaultPolicy, confirmInput, hasCompletedReview = true).isValid)
        assertFalse(JoiningProbationPolicy.validateProbationReview(alreadyConfirmed, okReview).isValid)
    }

    @Test
    fun extensionValidationEnforcesMaxCountAndCumulativeMonths() {
        val rec = sampleProbation(expectedIso = "2024-07-31")
        val validExt = ProbationExtensionInput(3, "2024-07-31", "Requires more ICU exposure.", "Approved", "2024-07-25")
        assertTrue(JoiningProbationPolicy.validateProbationExtension(rec, defaultPolicy, validExt).isValid)
        assertEquals(
            "2024-10-31",
            JoiningProbationPolicy.computeNewExpectedConfirmationAfterExtension(rec, "2024-07-31", 3),
        )

        // Cumulative months exceeded (4 + 3 = 7 > 6)
        val afterOne = rec.copy(status = ProbationStatus.EXTENDED.name, extensionCount = 1, totalExtensionMonths = 4)
        assertFalse(JoiningProbationPolicy.validateProbationExtension(afterOne, defaultPolicy, validExt).isValid)

        // Max extension count exceeded (2/2)
        val atMaxCount = rec.copy(status = ProbationStatus.EXTENDED.name, extensionCount = 2, totalExtensionMonths = 4)
        assertFalse(
            JoiningProbationPolicy.validateProbationExtension(
                atMaxCount,
                defaultPolicy,
                validExt.copy(extensionDurationMonths = 1),
            ).isValid,
        )

        // Cannot extend after confirmation
        val confirmed = rec.copy(status = ProbationStatus.CONFIRMED.name)
        assertFalse(JoiningProbationPolicy.validateProbationExtension(confirmed, defaultPolicy, validExt).isValid)
    }

    @Test
    fun rbacEnforcesHospitalAdminPolicyAndHrEmployeeProfileMgmt() {
        assertTrue(JoiningProbationPolicy.canConfigureProbationPolicy(UserRole.HOSPITAL_ADMIN, "hosp_a", "hosp_a"))
        assertFalse(JoiningProbationPolicy.canConfigureProbationPolicy(UserRole.HOSPITAL_ADMIN, "hosp_a", "hosp_b"))
        assertFalse(JoiningProbationPolicy.canConfigureProbationPolicy(UserRole.HR_MANAGER, "hosp_a", "hosp_a"))
        assertFalse(JoiningProbationPolicy.canConfigureProbationPolicy(UserRole.SUPER_ADMIN, null, "hosp_a"))

        // HR without permission denied
        assertFalse(
            JoiningProbationPolicy.canManageJoiningProbation(
                callerRole = UserRole.HR_MANAGER,
                callerHospitalId = "hosp_a",
                targetHospitalId = "hosp_a",
                hrPermissions = HrPermissions(employeeProfileMgmt = false),
                hrAccountActive = true,
            ),
        )
        // HR with permission allowed only inside own hospital when active
        assertTrue(
            JoiningProbationPolicy.canManageJoiningProbation(
                callerRole = UserRole.HR_MANAGER,
                callerHospitalId = "hosp_a",
                targetHospitalId = "hosp_a",
                hrPermissions = HrPermissions(employeeProfileMgmt = true),
                hrAccountActive = true,
            ),
        )
        assertFalse(
            JoiningProbationPolicy.canManageJoiningProbation(
                callerRole = UserRole.HR_MANAGER,
                callerHospitalId = "hosp_a",
                targetHospitalId = "hosp_b",
                hrPermissions = HrPermissions(employeeProfileMgmt = true),
                hrAccountActive = true,
            ),
        )
        assertFalse(
            JoiningProbationPolicy.canManageJoiningProbation(
                callerRole = UserRole.EMPLOYEE,
                callerHospitalId = "hosp_a",
                targetHospitalId = "hosp_a",
            ),
        )
    }

    @Test
    fun dashboardStatsFiltersAndMonthlySummariesAreAccurate() {
        val jr1 = JoiningRecord(
            id = "e1", hospitalId = "hosp_a", employeeId = "e1", employeeCode = "E001", employeeName = "Alice",
            joiningDateIso = "2024-01-10", departmentId = "d1", designationId = "g1", employmentType = "PERMANENT",
            joiningStatus = JoiningStatus.IN_PROGRESS.name, checklistTotalCount = 9, checklistCompletedCount = 3,
        )
        val jr2 = JoiningRecord(
            id = "e2", hospitalId = "hosp_a", employeeId = "e2", employeeCode = "E002", employeeName = "Bob",
            joiningDateIso = "2024-01-20", departmentId = "d2", designationId = "g2", employmentType = "CONTRACT",
            probationApplicable = false, joiningStatus = JoiningStatus.COMPLETED.name, checklistTotalCount = 9, checklistCompletedCount = 9,
        )
        val jr3 = JoiningRecord(
            id = "e3", hospitalId = "hosp_a", employeeId = "e3", employeeCode = "E003", employeeName = "Cara",
            joiningDateIso = "2024-02-05", departmentId = "d1", designationId = "g1", employmentType = "PERMANENT",
            joiningStatus = JoiningStatus.COMPLETED.name, checklistTotalCount = 9, checklistCompletedCount = 9,
        )

        val p1 = sampleProbation("e1", "2024-01-10", "2024-07-10", ProbationStatus.IN_PROGRESS)
        val p2 = sampleProbation("e2", "2024-01-20", "", ProbationStatus.NOT_APPLICABLE)
        val p3 = sampleProbation("e3", "2024-02-05", "2024-08-05", ProbationStatus.CONFIRMED, extensionCount = 1, totalExtensionMonths = 2, finalConfirmIso = "2024-10-05")

        val stats = JoiningProbationPolicy.computeDashboardStats(listOf(jr1, jr2, jr3), listOf(p1, p2, p3), "2024-07-15")
        assertEquals(3, stats.totalNewJoinings)
        assertEquals(1, stats.joiningChecklistPending)
        assertEquals(1, stats.employeesOnProbation)
        assertEquals(1, stats.confirmationDue)
        assertEquals(0, stats.probationExtended)
        assertEquals(1, stats.confirmedEmployees)

        val probMap = listOf(p1, p2, p3).associateBy { it.employeeId }
        val filteredDue = JoiningProbationPolicy.filterJoiningRecords(
            listOf(jr1, jr2, jr3),
            probMap,
            JoiningReportFilter(probationStatus = ProbationStatus.CONFIRMATION_DUE),
            "2024-07-15",
        )
        assertEquals(listOf("e1"), filteredDue.map { it.employeeId })

        val filteredContract = JoiningProbationPolicy.filterJoiningRecords(
            listOf(jr1, jr2, jr3),
            probMap,
            JoiningReportFilter(employmentType = EmploymentType.CONTRACT),
            "2024-07-15",
        )
        assertEquals(listOf("e2"), filteredContract.map { it.employeeId })

        val summaries = JoiningProbationPolicy.buildMonthlySummaries(listOf(jr1, jr2, jr3), listOf(p1, p2, p3))
        assertNotNull(summaries.firstOrNull { it.yearMonth == "2024-01" && it.joiningsCount == 2 && it.checklistPendingCount == 1 })
        assertNotNull(summaries.firstOrNull { it.yearMonth == "2024-10" && it.confirmedCount == 1 })

        // Suggested checklist has 9 items, never auto-completed
        assertEquals(9, JoiningProbationPolicy.suggestedChecklistTemplates("hosp_a").size)
    }

    @Test
    fun joiningProbationDashboardScreenRendersStatsAndSparkBanner() {
        val jr = JoiningRecord(
            id = "e1", hospitalId = "hosp_a", employeeId = "e1", employeeCode = "E001", employeeName = "Dr. Meera Joshi",
            joiningDateIso = "2024-01-31", departmentId = "d1", designationId = "g1", employmentType = "PERMANENT",
            joiningStatus = JoiningStatus.IN_PROGRESS.name, checklistTotalCount = 9, checklistCompletedCount = 4,
        )
        val prob = sampleProbation("e1", "2024-01-31", "2024-07-31", ProbationStatus.IN_PROGRESS)
        composeRule.setContent {
            MedStaffTheme {
                JoiningProbationDashboardScreen(
                    joiningState = UiState.Success(listOf(jr)),
                    filteredRecords = listOf(jr),
                    probationMap = mapOf("e1" to prob),
                    stats = JoiningProbationDashboardStats(1, 1, 1, 0, 0, 0),
                    employees = emptyList(),
                    departments = listOf(Department(id = "d1", name = "ICU")),
                    filter = JoiningReportFilter(),
                    canManage = true,
                    isHospitalAdmin = true,
                    onSearchChanged = {},
                    onProbationFilterSelected = {},
                    onDepartmentFilterSelected = {},
                    onCreateJoiningForEmployee = {},
                    onRecordClicked = {},
                    onOpenProbation = {},
                    onOpenChecklistTemplates = {},
                    onOpenProbationPolicy = {},
                    onOpenReports = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("joining_probation_dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("jp_policy_button").assertIsDisplayed()
        composeRule.onNodeWithTag("jp_reports_button").assertIsDisplayed()
    }

    @Test
    fun probationDetailScreenRendersActionButtonsAndHistory() {
        val rec = sampleProbation("e1", "2024-01-31", "2024-07-31", ProbationStatus.EXTENDED, extensionCount = 1, totalExtensionMonths = 2)
        composeRule.setContent {
            MedStaffTheme {
                ProbationDetailScreen(
                    record = rec,
                    policy = defaultPolicy,
                    reviewsState = UiState.Success(
                        listOf(ProbationReviewEntry("r1", "hosp_a", "e1", "2024-07-15", "RECOMMEND_EXTENSION", "Needs more time.", null, "u1", "HOSPITAL_ADMIN", "Admin")),
                    ),
                    extensionsState = UiState.Success(
                        listOf(ProbationExtensionEntry("x1", "hosp_a", "e1", 1, 2, "2024-07-31", "2024-07-31", "2024-09-30", "Extra training", null, "u1", "Admin", "2024-07-25")),
                    ),
                    confirmationsState = UiState.Success(emptyList<ProbationConfirmationEntry>()),
                    employeeDocuments = emptyList(),
                    canManage = true,
                    isBusy = false,
                    onSubmitReview = {},
                    onSubmitExtension = {},
                    onSubmitConfirmation = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("probation_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("probation_detail_list")
            .performScrollToNode(hasTestTag("jp_extend_button"))
        composeRule.onNodeWithTag("jp_confirm_employee_button").assertIsDisplayed()
        composeRule.onNodeWithTag("jp_review_button").assertIsDisplayed()
        composeRule.onNodeWithTag("jp_extend_button").assertIsDisplayed()
    }

    @Test
    fun joiningReportsScreenRendersMonthlySummary() {
        composeRule.setContent {
            MedStaffTheme {
                JoiningProbationReportsScreen(
                    filteredRecords = emptyList(),
                    probationMap = emptyMap(),
                    monthlySummaries = listOf(MonthlyJoiningProbationSummary("2024-07", 4, 2, 1, 1)),
                    filter = JoiningReportFilter(),
                    onUpdateFilter = {},
                    onResetFilters = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("joining_reports_screen").assertIsDisplayed()
        composeRule.onNodeWithText("2024-07").assertIsDisplayed()
    }
}
