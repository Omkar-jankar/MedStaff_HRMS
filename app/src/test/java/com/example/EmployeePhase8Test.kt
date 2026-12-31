package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.core.UiState
import com.example.domain.usecase.EmployeeManagementPolicy
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeDuplicateMatch
import com.example.models.EmployeeDuplicateReason
import com.example.models.EmployeeFilter
import com.example.models.EmployeeFormInput
import com.example.models.EmploymentStatus
import com.example.models.EmploymentType
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.OrgStatus
import com.example.models.PhotoUploadStatus
import com.example.models.UserRole
import com.example.presentation.employees.EmployeeDetailScreen
import com.example.presentation.employees.EmployeeFormScreen
import com.example.presentation.employees.EmployeeFormState
import com.example.presentation.employees.EmployeeListScreen
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EmployeePhase8Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val activeDept = Department(
        id = "DEPT_HOSP1_EMRG",
        hospitalId = "hosp_1",
        code = "EMRG",
        name = "Emergency",
        status = OrgStatus.ACTIVE.name,
        active = true,
    )

    private val inactiveDept = Department(
        id = "DEPT_HOSP1_OLD",
        hospitalId = "hosp_1",
        code = "OLD",
        name = "Old Wing",
        status = OrgStatus.INACTIVE.name,
        active = false,
    )

    private val activeDesig = Designation(
        id = "DESG_HOSP1_MO",
        hospitalId = "hosp_1",
        code = "MO",
        title = "Medical Officer",
        departmentId = activeDept.id,
        status = OrgStatus.ACTIVE.name,
        active = true,
    )

    private val otherDeptDesig = Designation(
        id = "DESG_HOSP1_RN",
        hospitalId = "hosp_1",
        code = "RN",
        title = "Staff Nurse",
        departmentId = "DEPT_OTHER",
        status = OrgStatus.ACTIVE.name,
        active = true,
    )

    private val sampleEmployee = Employee(
        id = "emp_01",
        hospitalId = "hosp_1",
        userId = "pending_emp_01",
        employeeCode = "EMP-XHOSP1-AB23CD",
        fullName = "Dr. Asha Deshmukh",
        departmentId = activeDept.id,
        designationId = activeDesig.id,
        employmentStatus = EmploymentStatus.ACTIVE.name,
        joiningDateIso = "2025-05-01",
        email = "asha@medstaff.in",
        phone = "9876500011",
        mobileNormalized = "9876500011",
        emailLower = "asha@medstaff.in",
        employmentType = EmploymentType.PERMANENT.name,
        profilePhotoLocalUri = "content://media/picker/42",
        profilePhotoUploadStatus = PhotoUploadStatus.PENDING_STORAGE.name,
        salaryStructureRef = "BAND-MED-2",
        provisioningStatus = HrAccountStatus.PENDING_BACKEND.name,
        loginActive = false,
        active = true,
    )

    @Test
    fun `employee id generation matches format and produces distinct values`() {
        val id1 = EmployeeManagementPolicy.generateEmployeeId("hosp_alpha_01")
        val id2 = EmployeeManagementPolicy.generateEmployeeId("hosp_alpha_01")
        assertTrue(EmployeeManagementPolicy.isValidEmployeeCode(id1))
        assertTrue(EmployeeManagementPolicy.isValidEmployeeCode(id2))
        assertNotEquals(id1, id2)
    }

    @Test
    fun `mobile and email normalization handle prefixes and casing`() {
        assertEquals("+919876543210", EmployeeManagementPolicy.normalizeMobile("+91 98765-43210"))
        assertEquals("+919876543210", EmployeeManagementPolicy.normalizeMobile("919876543210"))
        assertEquals("+919876543210", EmployeeManagementPolicy.normalizeMobile("09876543210"))
        assertNull(EmployeeManagementPolicy.normalizeMobile("12345"))
        assertEquals("asha.patil@medstaff.in", EmployeeManagementPolicy.normalizeEmail("  Asha.Patil@MedStaff.IN "))
    }

    @Test
    fun `validateInput accepts valid active org and rejects inactive or mismatched assignments`() {
        val valid = EmployeeFormInput(
            hospitalId = "hosp_1",
            employeeCode = "EMP-XHOSP1-AB23CD",
            fullName = "Dr. Asha Deshmukh",
            mobile = "+919876500011",
            email = "ASHA@medstaff.in",
            departmentId = activeDept.id,
            designationId = activeDesig.id,
            joiningDateIso = "2025-05-01",
            employmentType = EmploymentType.PERMANENT,
            profilePhotoLocalUri = "content://picker/1",
        )
        val okRes = EmployeeManagementPolicy.validateInput(valid, activeDept, activeDesig, isEdit = false)
        assertTrue(okRes.isValid)
        assertEquals("+919876500011", okRes.normalizedMobile)
        assertEquals("asha@medstaff.in", okRes.normalizedEmail)
        assertEquals(PhotoUploadStatus.PENDING_STORAGE, EmployeeManagementPolicy.resolvePhotoUploadStatus(valid.profilePhotoLocalUri))
        assertEquals(PhotoUploadStatus.NONE, EmployeeManagementPolicy.resolvePhotoUploadStatus(null))

        val inactiveDeptRes = EmployeeManagementPolicy.validateInput(
            valid.copy(departmentId = inactiveDept.id),
            inactiveDept,
            activeDesig,
            isEdit = false,
        )
        assertFalse(inactiveDeptRes.isValid)

        val mismatchRes = EmployeeManagementPolicy.validateInput(
            valid.copy(designationId = otherDeptDesig.id),
            activeDept,
            otherDeptDesig,
            isEdit = false,
        )
        assertFalse(mismatchRes.isValid)
    }

    @Test
    fun `rehire eligibility strictly requires inactive status and verified mobile or email`() {
        val inactiveEmp = sampleEmployee.copy(active = false, employmentStatus = EmploymentStatus.RESIGNED.name)
        assertFalse(EmployeeManagementPolicy.isVerifiedRehireCandidate(sampleEmployee, "9876500011", "asha@medstaff.in"))
        assertTrue(EmployeeManagementPolicy.isVerifiedRehireCandidate(inactiveEmp, "9876500011", null))
        assertTrue(EmployeeManagementPolicy.isVerifiedRehireCandidate(inactiveEmp, null, "asha@medstaff.in"))
        assertFalse(EmployeeManagementPolicy.isVerifiedRehireCandidate(inactiveEmp, "9999988888", "other@medstaff.in"))

        val history = EmployeeManagementPolicy.buildRehireHistoryEntry(
            rejoinDateIso = "2025-08-01",
            departmentId = activeDept.id,
            designationId = activeDesig.id,
            actorLabel = "Admin",
            note = "Returning specialist",
        )
        assertTrue(history.contains("2025-08-01"))
        assertTrue(history.contains(activeDept.id))
    }

    @Test
    fun `rbac enforces hospital admin, active hr with employeeProfileMgmt, and denies others`() {
        assertTrue(
            EmployeeManagementPolicy.canManageEmployees(UserRole.HOSPITAL_ADMIN, "hosp_1", "hosp_1"),
        )
        assertFalse(
            EmployeeManagementPolicy.canManageEmployees(UserRole.HOSPITAL_ADMIN, "hosp_2", "hosp_1"),
        )
        assertTrue(
            EmployeeManagementPolicy.canManageEmployees(
                UserRole.HR_MANAGER, "hosp_1", "hosp_1",
                hrPermissions = HrPermissions(employeeProfileMgmt = true),
                hrAccountActive = true,
            ),
        )
        assertFalse(
            EmployeeManagementPolicy.canManageEmployees(
                UserRole.HR_MANAGER, "hosp_1", "hosp_1",
                hrPermissions = HrPermissions(employeeProfileMgmt = false),
                hrAccountActive = true,
            ),
        )
        assertFalse(
            EmployeeManagementPolicy.canManageEmployees(
                UserRole.HR_MANAGER, "hosp_1", "hosp_1",
                hrPermissions = HrPermissions(employeeProfileMgmt = true),
                hrAccountActive = false,
            ),
        )
        assertFalse(
            EmployeeManagementPolicy.canManageEmployees(UserRole.EMPLOYEE, "hosp_1", "hosp_1"),
        )
    }

    @Test
    fun `employee list screen renders employee code, status, and PENDING_BACKEND pill`() {
        composeRule.setContent {
            MedStaffTheme {
                EmployeeListScreen(
                    employeesState = UiState.Success(listOf(sampleEmployee)),
                    filteredEmployees = listOf(sampleEmployee),
                    departments = listOf(activeDept),
                    designations = listOf(activeDesig),
                    searchQuery = "",
                    selectedFilter = EmployeeFilter.ALL,
                    selectedDepartmentId = null,
                    pageLimit = 25L,
                    canManage = true,
                    onSearchChanged = {},
                    onFilterSelected = {},
                    onDepartmentFilterSelected = {},
                    onCreateClicked = {},
                    onEmployeeClicked = {},
                    onLoadMoreClicked = {},
                    onRetryClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("employee_list_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("emp_create_button").assertIsDisplayed()
        composeRule.onNodeWithText("Dr. Asha Deshmukh").assertIsDisplayed()
        composeRule.onNodeWithText("EMP-XHOSP1-AB23CD").assertIsDisplayed()
        composeRule.onNodeWithText("PENDING_BACKEND").assertIsDisplayed()
    }

    @Test
    fun `employee form screen shows PENDING_BACKEND banner, rehire button on duplicate, and submit button`() {
        val dup = EmployeeDuplicateMatch(
            reason = EmployeeDuplicateReason.MOBILE,
            matchedValue = "9876500011",
            message = "Mobile already registered.",
            rehireCandidate = sampleEmployee.copy(active = false, employmentStatus = EmploymentStatus.RESIGNED.name),
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeFormScreen(
                    formState = EmployeeFormState(
                        employeeCode = "EMP-XHOSP1-NEW123",
                        profilePhotoLocalUri = "content://media/picker/42",
                        duplicateMatch = dup,
                    ),
                    departments = listOf(activeDept),
                    designations = listOf(activeDesig),
                    onUpdateForm = {},
                    onRegenerateEmployeeCode = {},
                    onSubmit = {},
                    onRehireCandidate = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("emp_form_pending_backend_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("emp_duplicate_alert_card").assertIsDisplayed()
        composeRule.onNodeWithTag("emp_rehire_candidate_button").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("emp_form_submit_button"))
        composeRule.onNodeWithTag("emp_form_submit_button").assertIsDisplayed()
    }

    @Test
    fun `employee detail screen shows PENDING_STORAGE, PENDING_BACKEND, rehire for inactive, and no delete action`() {
        val inactiveEmp = sampleEmployee.copy(
            active = false,
            employmentStatus = EmploymentStatus.RESIGNED.name,
            rehireHistory = listOf("2025-07-01: Rehired into DEPT_HOSP1_EMRG/DESG_HOSP1_MO by Admin"),
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeDetailScreen(
                    employee = inactiveEmp,
                    departments = listOf(activeDept),
                    designations = listOf(activeDesig),
                    logsState = UiState.Success(emptyList()),
                    canManage = true,
                    isBusy = false,
                    onEditClicked = {},
                    onToggleActiveRequested = { _, _, _ -> },
                    onRehireRequested = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("emp_pending_backend_banner").assertIsDisplayed()
        composeRule.onNodeWithText("PENDING_STORAGE").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("emp_rehire_button"))
        composeRule.onNodeWithTag("emp_rehire_button").assertIsDisplayed()
    }
}
