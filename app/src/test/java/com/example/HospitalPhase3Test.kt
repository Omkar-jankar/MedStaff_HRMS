package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.example.core.UiState
import com.example.data.remote.SuperAdminAuthBackendClient
import com.example.models.AdminAccountStatus
import com.example.models.AdminProvisionResult
import com.example.models.Hospital
import com.example.models.HospitalAdminInput
import com.example.models.HospitalFilter
import com.example.models.HospitalStatus
import com.example.models.HospitalType
import com.example.presentation.hospitals.CreateHospitalAdminDialog
import com.example.presentation.hospitals.HospitalAdminFormState
import com.example.presentation.hospitals.HospitalDetailScreen
import com.example.presentation.hospitals.HospitalFormState
import com.example.presentation.hospitals.HospitalManagementScreen
import com.example.presentation.hospitals.HospitalManagementViewModel
import com.example.presentation.hospitals.HospitalRegistrationScreen
import com.example.ui.theme.MedStaffTheme
import com.example.utils.HospitalIdGenerator
import com.example.utils.LocaleHelper
import kotlinx.coroutines.test.runTest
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
@Config(sdk = [36])
class HospitalPhase3Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun idGeneratorProducesUniqueIdsAndStrongTemporaryPasswords() {
        val h1 = HospitalIdGenerator.generateHospitalId("2026")
        val h2 = HospitalIdGenerator.generateHospitalId("2026")
        assertTrue(h1.startsWith("HSP-2026-"))
        assertNotEquals(h1, h2)

        val u1 = HospitalIdGenerator.generateAdminUserId(h1)
        val u2 = HospitalIdGenerator.generateAdminUserId(h1)
        assertTrue(u1.startsWith("HADM-"))
        assertNotEquals(u1, u2)

        val pwd = HospitalIdGenerator.generateTemporaryPassword(14)
        assertEquals(14, pwd.length)
        assertTrue(pwd.any { it.isUpperCase() })
        assertTrue(pwd.any { it.isLowerCase() })
        assertTrue(pwd.any { it.isDigit() })
        assertTrue(pwd.any { !it.isLetterOrDigit() })

        assertEquals("mh_reg_2026_01", HospitalIdGenerator.normalizeIndexKey("MH/REG-2026 01"))
    }

    @Test
    fun hospitalFormValidationCatchesMissingAndMalformedFields() {
        val invalid = HospitalFormState(
            name = "A",
            registrationNumber = "",
            email = "bad-email",
            officialMobile = "123",
            address = "1",
            city = "",
            district = "",
            state = "",
            pinCode = "4110",
            contactPerson = "",
            registrationDateIso = "24-12-2026",
        )
        val errors = HospitalManagementViewModel.validateHospitalForm(invalid)
        assertTrue(errors.containsKey("name"))
        assertTrue(errors.containsKey("registrationNumber"))
        assertTrue(errors.containsKey("email"))
        assertTrue(errors.containsKey("officialMobile"))
        assertTrue(errors.containsKey("address"))
        assertTrue(errors.containsKey("city"))
        assertTrue(errors.containsKey("district"))
        assertTrue(errors.containsKey("state"))
        assertTrue(errors.containsKey("pinCode"))
        assertTrue(errors.containsKey("contactPerson"))
        assertTrue(errors.containsKey("registrationDateIso"))

        val valid = HospitalFormState(
            hospitalId = "HSP-2026-VALID1",
            name = "City Care Hospital",
            registrationNumber = "MH-REG-4040",
            hospitalType = HospitalType.PRIVATE,
            email = "admin@citycare.org",
            officialMobile = "9876543210",
            address = "42 Station Road",
            city = "Pune",
            district = "Pune",
            state = "Maharashtra",
            pinCode = "411001",
            contactPerson = "Dr. A. Kulkarni",
            registrationDateIso = "2026-12-24",
            status = HospitalStatus.ACTIVE,
        )
        assertTrue(HospitalManagementViewModel.validateHospitalForm(valid).isEmpty())
    }

    @Test
    fun adminProvisionClientReturnsBackendNotConfiguredWithoutHttpsBackend() = runTest {
        val client = SuperAdminAuthBackendClient(baseUrlProvider = { "NOT_CONFIGURED" })
        val result = client.provisionHospitalAdmin(
            idToken = "token",
            input = HospitalAdminInput(
                hospitalId = "HSP-2026-ABC123",
                fullName = "Dr. Anita",
                mobile = "9876543210",
                email = "anita@hosp.org",
                userId = "HADM-ABC123-Q1W2",
                temporaryPassword = HospitalIdGenerator.generateTemporaryPassword(),
            ),
        )
        assertTrue(result is AdminProvisionResult.BackendNotConfigured)
    }

    @Test
    fun hospitalManagementScreenDisplaysCardsFiltersAndRegisterFab() {
        var registerClicks = 0
        val hospital = Hospital(
            id = "HSP-2026-TEST01",
            hospitalCode = "HSP-2026-TEST01",
            name = "Metro Care",
            city = "Nagpur",
            state = "Maharashtra",
            registrationDateIso = "2026-12-24",
            status = HospitalStatus.ACTIVE.name,
            active = true,
            primaryAdminName = "Dr. Rao",
            primaryAdminUserId = "HADM-TEST01-K9M2",
            primaryAdminStatus = AdminAccountStatus.ACTIVE.name,
        )
        composeTestRule.setContent {
            MedStaffTheme {
                HospitalManagementScreen(
                    hospitalsState = UiState.Success(listOf(hospital)),
                    filteredHospitals = listOf(hospital),
                    searchQuery = "",
                    selectedFilter = HospitalFilter.ALL,
                    onSearchChanged = {},
                    onFilterSelected = {},
                    onRegisterClicked = { registerClicks++ },
                    onHospitalClicked = {},
                    onEditClicked = {},
                    onStatusChangeRequested = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hospital Management").assertIsDisplayed()
        composeTestRule.onNodeWithText("Metro Care").assertIsDisplayed()
        composeTestRule.onNodeWithText("HSP-2026-TEST01").assertIsDisplayed()
        composeTestRule.onNodeWithTag("register_hospital_fab").performClick()
        assertEquals(1, registerClicks)
    }

    @Test
    fun hospitalRegistrationScreenDisplaysAutoIdAndPhotoPicker() {
        var regenerated = 0
        composeTestRule.setContent {
            MedStaffTheme {
                HospitalRegistrationScreen(
                    formState = HospitalFormState(hospitalId = "HSP-2026-FORM99"),
                    onUpdateForm = {},
                    onRegenerateId = { regenerated++ },
                    onSubmit = {},
                    onBackClicked = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Register New Hospital").assertIsDisplayed()
        composeTestRule.onNodeWithText("HSP-2026-FORM99").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pick_hospital_logo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("regenerate_hospital_id_button").performClick()
        assertEquals(1, regenerated)
    }

    @Test
    fun hospitalDetailScreenShowsCreateAdminButtonWhenUnassignedAndTriggersClick() {
        var createAdminClicks = 0
        val hospital = Hospital(
            id = "HSP-2026-DET001",
            hospitalCode = "HSP-2026-DET001",
            name = "Apex General",
            registrationNumber = "MH-REG-77",
            hospitalType = HospitalType.TRUST.name,
            city = "Nashik",
            state = "Maharashtra",
            status = HospitalStatus.ACTIVE.name,
            active = true,
        )
        composeTestRule.setContent {
            MedStaffTheme {
                HospitalDetailScreen(
                    hospital = hospital,
                    auditLogsState = UiState.Success(emptyList()),
                    isActionInProgress = false,
                    onEditClicked = {},
                    onStatusChanged = {},
                    onCreateAdminClicked = { createAdminClicks++ },
                    onToggleAdminActive = {},
                    onResetAdminClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Apex General").assertIsDisplayed()
        composeTestRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("create_initial_admin_button"))
        composeTestRule.onNodeWithTag("create_initial_admin_button").performClick()
        assertEquals(1, createAdminClicks)
    }

    @Test
    fun createHospitalAdminDialogDisplaysLinkedHospitalAndSubmit() {
        var submitted = 0
        composeTestRule.setContent {
            MedStaffTheme {
                CreateHospitalAdminDialog(
                    state = HospitalAdminFormState(
                        isOpen = true,
                        hospitalId = "HSP-2026-ADM001",
                        userId = "HADM-ADM001-X1Y2",
                        temporaryPassword = HospitalIdGenerator.generateTemporaryPassword(),
                    ),
                    onUpdateForm = {},
                    onRegenerateCredentials = {},
                    onSubmit = { submitted++ },
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Linked Hospital ID: HSP-2026-ADM001").assertIsDisplayed()
        composeTestRule.onNodeWithTag("submit_create_admin_button").performClick()
        assertEquals(1, submitted)
    }

    @Test
    fun phase3MarathiStringsResolveProperly() {
        val baseContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mrContext = LocaleHelper.createLocalizedContext(baseContext, "mr")
        assertEquals("रुग्णालय व्यवस्थापन", mrContext.getString(R.string.hosp_mgmt_title))
        assertEquals("नवीन रुग्णालय नोंदणी", mrContext.getString(R.string.hosp_register_title))
        assertEquals("रुग्णालय प्रोफाइल", mrContext.getString(R.string.hosp_detail_title))
        assertEquals("प्रारंभिक अ‍ॅडमिन तयार करा", mrContext.getString(R.string.hosp_create_admin_button))
        assertFalse(mrContext.getString(R.string.hosp_admin_rules_note).isBlank())
    }
}
