package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.core.UiState
import com.example.domain.usecase.OrgManagementPolicy
import com.example.models.Department
import com.example.models.DepartmentEmployeeCount
import com.example.models.DepartmentFormInput
import com.example.models.Designation
import com.example.models.DesignationFormInput
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.OrgFilter
import com.example.models.OrgSelectionValidationResult
import com.example.models.UserRole
import com.example.presentation.org.DepartmentFormScreen
import com.example.presentation.org.DepartmentFormState
import com.example.presentation.org.DepartmentListScreen
import com.example.presentation.org.DesignationListScreen
import com.example.presentation.org.OrgSelectionFieldGroup
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrgPhase7Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun idGenerationAndNormalizationAreUniqueAndCanonical() {
        val d1 = OrgManagementPolicy.generateDepartmentId("HOSP_ALPHA_1")
        val d2 = OrgManagementPolicy.generateDepartmentId("HOSP_ALPHA_1")
        val g1 = OrgManagementPolicy.generateDesignationId("HOSP_ALPHA_1")
        assertTrue(d1.startsWith("DEPT_"))
        assertTrue(g1.startsWith("DESG_"))
        assertNotEquals(d1, d2)

        assertEquals("emergency care", OrgManagementPolicy.normalizeName("  Emergency   Care  "))
        assertEquals("EMRG_1", OrgManagementPolicy.normalizeCode("  emrg 1 "))

        val k1 = OrgManagementPolicy.departmentNameIndexKey(OrgManagementPolicy.normalizeName("ICU"))
        val k2 = OrgManagementPolicy.departmentNameIndexKey(OrgManagementPolicy.normalizeName("  icu  "))
        assertEquals(k1, k2)

        val dg1 = OrgManagementPolicy.designationCodeIndexKey("DEPT_1", "MO")
        val dg2 = OrgManagementPolicy.designationCodeIndexKey("DEPT_2", "MO")
        assertNotEquals(dg1, dg2)
    }

    @Test
    fun validatorsRejectInvalidDepartmentAndDesignationInputs() {
        val badDept = OrgManagementPolicy.validateDepartmentInput(
            DepartmentFormInput(hospitalId = "H1", name = "A", code = "bad code!"),
        )
        assertFalse(badDept.isValid)
        assertTrue(badDept.nameError != null && badDept.codeError != null)

        val goodDept = OrgManagementPolicy.validateDepartmentInput(
            DepartmentFormInput(hospitalId = "H1", name = "Cardiology", code = "CARD-01"),
        )
        assertTrue(goodDept.isValid)
        assertEquals("cardiology", goodDept.normalizedName)
        assertEquals("CARD-01", goodDept.normalizedCode)

        val badDesig = OrgManagementPolicy.validateDesignationInput(
            DesignationFormInput(hospitalId = "H1", departmentId = "", name = "X", code = "1", gradeLevel = 25),
        )
        assertFalse(badDesig.isValid)
        assertTrue(badDesig.departmentError != null && badDesig.gradeLevelError != null)
    }

    @Test
    fun hrPermissionIntegrationEnforcesLeastPrivilege() {
        val defaults = HrPermissions()
        assertFalse(defaults.departmentMgmt)
        assertFalse(defaults.designationMgmt)
        assertFalse(defaults.holidayCalendarMgmt)
        assertFalse(defaults.staffShortageMgmt)
        assertFalse(defaults.shiftReplacementMgmt)
        assertEquals(63, HrPermissionKey.entries.size)
        assertFalse(defaults.leavePolicyMgmt)
        assertFalse(defaults.leaveRequestMgmt)
        assertFalse(defaults.leaveBalanceMgmt)
        assertFalse(defaults.leaveAccrualMgmt)
        assertFalse(defaults.leaveReportView)

        // Hospital Admin manages both inside own hospital
        assertTrue(OrgManagementPolicy.canManageDepartments(UserRole.HOSPITAL_ADMIN, "H1", "H1"))
        assertFalse(OrgManagementPolicy.canManageDepartments(UserRole.HOSPITAL_ADMIN, "H1", "H2"))

        // HR denied by default
        assertFalse(OrgManagementPolicy.canManageDepartments(UserRole.HR_MANAGER, "H1", "H1", defaults, hrAccountActive = true))
        assertFalse(OrgManagementPolicy.canManageDesignations(UserRole.HR_MANAGER, "H1", "H1", defaults, hrAccountActive = true))

        // HR granted ONLY departmentMgmt cannot manage designations
        val deptOnly = defaults.withPermission(HrPermissionKey.DEPARTMENT_MANAGEMENT, true)
        assertTrue(OrgManagementPolicy.canManageDepartments(UserRole.HR_MANAGER, "H1", "H1", deptOnly, hrAccountActive = true))
        assertFalse(OrgManagementPolicy.canManageDesignations(UserRole.HR_MANAGER, "H1", "H1", deptOnly, hrAccountActive = true))
        // Inactive HR loses access immediately
        assertFalse(OrgManagementPolicy.canManageDepartments(UserRole.HR_MANAGER, "H1", "H1", deptOnly, hrAccountActive = false))

        // Employee and Super Admin cannot use operational org management directly
        assertFalse(OrgManagementPolicy.canManageDepartments(UserRole.EMPLOYEE, "H1", "H1"))
        assertFalse(OrgManagementPolicy.canManageDesignations(UserRole.SUPER_ADMIN, null, "H1"))
    }

    @Test
    fun deactivationWarningsPreserveHistoryMessage() {
        val deptWarn = OrgManagementPolicy.buildDepartmentDeactivationWarning("Emergency", 12, 4)
        assertTrue(deptWarn.contains("12 employee(s)"))
        assertTrue(deptWarn.contains("4 designation(s)"))
        assertTrue(deptWarn.contains("NOT be deleted"))

        val desigWarn = OrgManagementPolicy.buildDesignationDeactivationWarning("Staff Nurse", 7)
        assertTrue(desigWarn.contains("7 employee(s)"))
        assertTrue(desigWarn.contains("NOT be deleted"))
    }

    @Test
    fun phase8EmployeeOrgSelectionRejectsInactiveAndCrossDeptMismatch() {
        val activeDept = Department(id = "D1", hospitalId = "H1", code = "EMRG", name = "Emergency", status = "ACTIVE", active = true)
        val inactiveDept = Department(id = "D2", hospitalId = "H1", code = "OLD", name = "Old Ward", status = "INACTIVE", active = false)
        val otherHospDept = Department(id = "D3", hospitalId = "H2", code = "ICU", name = "ICU", status = "ACTIVE", active = true)

        val validDesig = Designation(id = "G1", hospitalId = "H1", code = "MO", title = "Medical Officer", departmentId = "D1", status = "ACTIVE", active = true)
        val wrongDeptDesig = Designation(id = "G2", hospitalId = "H1", code = "NS", title = "Nurse", departmentId = "D2", status = "ACTIVE", active = true)
        val inactiveDesig = Designation(id = "G3", hospitalId = "H1", code = "SR", title = "Senior Resident", departmentId = "D1", status = "INACTIVE", active = false)

        val ok = OrgManagementPolicy.validateEmployeeOrgSelection("H1", activeDept, validDesig)
        assertTrue(ok is OrgSelectionValidationResult.Valid)

        assertTrue(OrgManagementPolicy.validateEmployeeOrgSelection("H1", inactiveDept, validDesig) is OrgSelectionValidationResult.Invalid)
        assertTrue(OrgManagementPolicy.validateEmployeeOrgSelection("H1", otherHospDept, validDesig) is OrgSelectionValidationResult.Invalid)
        assertTrue(OrgManagementPolicy.validateEmployeeOrgSelection("H1", activeDept, wrongDeptDesig) is OrgSelectionValidationResult.Invalid)
        assertTrue(OrgManagementPolicy.validateEmployeeOrgSelection("H1", activeDept, inactiveDesig) is OrgSelectionValidationResult.Invalid)
    }

    @Test
    fun departmentListScreenRendersCountsAndFilters() {
        val dept = Department(id = "DEPT_1", hospitalId = "H1", code = "EMRG", name = "Emergency", status = "ACTIVE", active = true)
        val counts = mapOf("DEPT_1" to DepartmentEmployeeCount("DEPT_1", "Emergency", "EMRG", true, 14, 3))
        var created = false

        composeRule.setContent {
            MedStaffTheme {
                DepartmentListScreen(
                    departmentsState = UiState.Success(listOf(dept)),
                    filteredDepartments = listOf(dept),
                    departmentCounts = counts,
                    searchQuery = "",
                    selectedFilter = OrgFilter.ALL,
                    pageLimit = 50L,
                    canManage = true,
                    onSearchChanged = {},
                    onFilterSelected = {},
                    onCreateClicked = { created = true },
                    onDepartmentClicked = {},
                    onLoadMoreClicked = {},
                    onRetryClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("department_list_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("dept_card_EMRG").assertIsDisplayed()
        composeRule.onNodeWithTag("dept_create_button").performClick()
        assertTrue(created)
    }

    @Test
    fun departmentFormScreenRendersValidationAndSubmit() {
        composeRule.setContent {
            MedStaffTheme {
                DepartmentFormScreen(
                    formState = DepartmentFormState(name = "ICU", code = "ICU", nameError = null),
                    onUpdateForm = {},
                    onSubmit = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("department_form_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("dept_form_submit_button"))
        composeRule.onNodeWithTag("dept_form_submit_button").assertIsDisplayed()
    }

    @Test
    fun designationListScreenRendersCards() {
        val dept = Department(id = "D1", hospitalId = "H1", code = "ICU", name = "ICU", status = "ACTIVE", active = true)
        val desig = Designation(id = "G1", hospitalId = "H1", code = "RN", title = "Registered Nurse", departmentId = "D1", status = "ACTIVE", active = true)
        composeRule.setContent {
            MedStaffTheme {
                DesignationListScreen(
                    designationsState = UiState.Success(listOf(desig)),
                    filteredDesignations = listOf(desig),
                    departments = listOf(dept),
                    employeeCounts = mapOf("G1" to 9),
                    searchQuery = "",
                    selectedFilter = OrgFilter.ALL,
                    selectedDepartmentFilter = null,
                    pageLimit = 100L,
                    canManage = true,
                    onSearchChanged = {},
                    onFilterSelected = {},
                    onDepartmentFilterSelected = {},
                    onCreateClicked = {},
                    onDesignationClicked = {},
                    onLoadMoreClicked = {},
                    onRetryClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("designation_list_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("desig_card_RN").assertIsDisplayed()
    }

    @Test
    fun orgSelectionFieldGroupRendersActiveSelectors() {
        val d1 = Department(id = "D1", hospitalId = "H1", code = "ICU", name = "ICU", status = "ACTIVE", active = true)
        val g1 = Designation(id = "G1", hospitalId = "H1", code = "RN", title = "Registered Nurse", departmentId = "D1", status = "ACTIVE", active = true)
        composeRule.setContent {
            MedStaffTheme {
                OrgSelectionFieldGroup(
                    departments = listOf(d1),
                    designations = listOf(g1),
                    selectedDepartmentId = "D1",
                    selectedDesignationId = "G1",
                    onSelectionChanged = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithTag("org_department_selector").assertIsDisplayed()
        composeRule.onNodeWithTag("org_designation_selector").assertIsDisplayed()
    }
}
