package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.UiState
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.DocumentCategory
import com.example.models.DocumentDashboardStats
import com.example.models.DocumentFileMetadata
import com.example.models.DocumentFilter
import com.example.models.DocumentStorageStatus
import com.example.models.DocumentVerificationStatus
import com.example.models.Employee
import com.example.models.EmployeeDocument
import com.example.models.EmployeeIdCard
import com.example.models.Hospital
import com.example.models.HrPermissions
import com.example.models.QrVerificationPreview
import com.example.models.UserRole
import com.example.presentation.documents.DigitalIdCardScreen
import com.example.presentation.documents.DocumentDashboardScreen
import com.example.presentation.documents.DocumentDetailScreen
import com.example.repositories.SparkPendingStorageRepository
import com.example.services.IdCardPdfGenerator
import com.example.services.QrCodeGenerator
import com.example.ui.theme.MedStaffTheme
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentIdCardPhase9Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleHospital = Hospital(
        id = "hosp_test",
        hospitalCode = "MED-TST1",
        name = "Test City Hospital",
        city = "Pune",
        state = "Maharashtra",
        address = "123 Station Road",
        officialMobile = "+919800011223",
        email = "desk@testhosp.in",
    )

    private val sampleEmployee = Employee(
        id = "emp_01",
        hospitalId = "hosp_test",
        userId = "uid_emp_01",
        employeeCode = "EMP-TST1-AB12CD",
        fullName = "Dr. Snehal Kulkarni",
        departmentId = "dept_icu",
        designationId = "desg_sr",
        employmentStatus = "ACTIVE",
        joiningDateIso = "2024-06-01",
        employmentType = "PERMANENT",
        active = true,
    )

    private val sampleDoc = EmployeeDocument(
        id = "doc_01",
        hospitalId = "hosp_test",
        employeeId = "emp_01",
        employeeCode = "EMP-TST1-AB12CD",
        employeeName = "Dr. Snehal Kulkarni",
        employeeUserId = "uid_emp_01",
        category = DocumentCategory.AADHAAR_CARD.name,
        title = "Aadhaar Card Copy",
        maskedDocumentNumber = "XXXX-XXXX-4321",
        uploadedDateIso = "2026-12-25",
        uploadedByUid = "uid_admin",
        uploadedByLabel = "Hospital Admin",
        verificationStatus = DocumentVerificationStatus.PENDING.name,
        storageStatus = DocumentStorageStatus.PENDING_STORAGE.name,
        fileName = "aadhaar.pdf",
        fileExtension = "pdf",
        mimeType = "application/pdf",
        fileSizeBytes = 120_000L,
    )

    @Test
    fun all13DocumentCategoriesPresent() {
        val cats = DocumentCategory.entries.map { it.name }.toSet()
        assertEquals(13, cats.size)
        assertTrue(cats.contains("AADHAAR_CARD"))
        assertTrue(cats.contains("PAN_CARD"))
        assertTrue(cats.contains("PASSPORT"))
        assertTrue(cats.contains("DRIVING_LICENSE"))
        assertTrue(cats.contains("EDUCATION_CERTIFICATES"))
        assertTrue(cats.contains("EXPERIENCE_CERTIFICATES"))
        assertTrue(cats.contains("JOINING_LETTER"))
        assertTrue(cats.contains("APPOINTMENT_LETTER"))
        assertTrue(cats.contains("OFFER_LETTER"))
        assertTrue(cats.contains("ADDRESS_PROOF"))
        assertTrue(cats.contains("BANK_DETAILS_DOCUMENT"))
        assertTrue(cats.contains("MEDICAL_CERTIFICATE"))
        assertTrue(cats.contains("OTHER_DOCUMENTS"))
    }

    @Test
    fun maskingAndAuditSanitizationHideRawNumbersAndPaths() {
        assertEquals("XXXX-XXXX-4321", DocumentIdCardPolicy.maskDocumentNumber(DocumentCategory.AADHAAR_CARD, "1234 5678 4321"))
        assertEquals("XXXXX1234F", DocumentIdCardPolicy.maskDocumentNumber(DocumentCategory.PAN_CARD, "ABCDE1234F"))
        assertEquals("XXXX-XXXX-9876", DocumentIdCardPolicy.maskDocumentNumber(DocumentCategory.BANK_DETAILS_DOCUMENT, "0001234569876"))
        assertNull(DocumentIdCardPolicy.maskDocumentNumber(DocumentCategory.OTHER_DOCUMENTS, "   "))

        val sanitized = DocumentIdCardPolicy.sanitizeForAudit(
            "Uploaded 123456789012 ABCDE1234F from content://media/picker/99",
        )
        assertFalse(sanitized.contains("123456789012"))
        assertFalse(sanitized.contains("ABCDE1234F"))
        assertFalse(sanitized.contains("content://"))
    }

    @Test
    fun fileValidationAllowsPdfJpgJpegPngUpTo10MbAndBlocksOthers() {
        assertTrue(DocumentIdCardPolicy.validateFileSelection("id.pdf", "application/pdf", 500_000L).isValid)
        assertTrue(DocumentIdCardPolicy.validateFileSelection("scan.jpg", "image/jpeg", 1024L).isValid)
        assertTrue(DocumentIdCardPolicy.validateFileSelection("scan.jpeg", "image/jpg", 1024L).isValid)
        assertTrue(DocumentIdCardPolicy.validateFileSelection("cert.png", "image/png", 2048L).isValid)

        assertFalse(DocumentIdCardPolicy.validateFileSelection("malware.apk", "application/vnd.android.package-archive", 1000L).isValid)
        assertFalse(DocumentIdCardPolicy.validateFileSelection("notes.txt", "text/plain", 100L).isValid)
        assertFalse(DocumentIdCardPolicy.validateFileSelection("spoof.pdf", "image/png", 100L).isValid)
        assertFalse(DocumentIdCardPolicy.validateFileSelection("empty.pdf", "application/pdf", 0L).isValid)
        assertFalse(DocumentIdCardPolicy.validateFileSelection("huge.pdf", "application/pdf", 11L * 1024L * 1024L).isValid)
    }

    @Test
    fun verificationWorkflowBlocksSelfVerifyAndRequiresRejectionReason() {
        val selfAttempt = DocumentIdCardPolicy.validateVerificationTransition(
            sampleDoc, DocumentVerificationStatus.VERIFIED, "Looks fine", "uid_emp_01",
        )
        assertFalse(selfAttempt.isAllowed)

        val shortReject = DocumentIdCardPolicy.validateVerificationTransition(
            sampleDoc, DocumentVerificationStatus.REJECTED, "no", "uid_admin",
        )
        assertFalse(shortReject.isAllowed)

        val validReject = DocumentIdCardPolicy.validateVerificationTransition(
            sampleDoc, DocumentVerificationStatus.REJECTED, "Blurry scan uploaded", "uid_admin",
        )
        assertTrue(validReject.isAllowed)

        val archivedDoc = sampleDoc.copy(
            verificationStatus = DocumentVerificationStatus.ARCHIVED.name,
            archived = true,
        )
        assertFalse(
            DocumentIdCardPolicy.validateVerificationTransition(
                archivedDoc, DocumentVerificationStatus.VERIFIED, "Reopen", "uid_admin",
            ).isAllowed,
        )
    }

    @Test
    fun rbacEnforcesHospitalAdminAndAuthorizedHrOnly() {
        assertTrue(DocumentIdCardPolicy.canManageDocuments(UserRole.HOSPITAL_ADMIN, "hosp_a", "hosp_a"))
        assertFalse(DocumentIdCardPolicy.canManageDocuments(UserRole.HOSPITAL_ADMIN, "hosp_b", "hosp_a"))
        assertFalse(DocumentIdCardPolicy.canManageDocuments(UserRole.HR_MANAGER, "hosp_a", "hosp_a", HrPermissions(employeeDocumentMgmt = false), true))
        assertFalse(DocumentIdCardPolicy.canManageDocuments(UserRole.HR_MANAGER, "hosp_a", "hosp_a", HrPermissions(employeeDocumentMgmt = true), false))
        assertTrue(DocumentIdCardPolicy.canManageDocuments(UserRole.HR_MANAGER, "hosp_a", "hosp_a", HrPermissions(employeeDocumentMgmt = true), true))
        assertFalse(DocumentIdCardPolicy.canManageDocuments(UserRole.EMPLOYEE, "hosp_a", "hosp_a"))
    }

    @Test
    fun qrTokenAndPayloadExcludeSensitiveDataAndEncodeMatrix() {
        val token = DocumentIdCardPolicy.generateOpaqueQrToken()
        assertTrue(token.startsWith("MSID-"))
        val payload = DocumentIdCardPolicy.buildQrPayload(token)
        assertTrue(DocumentIdCardPolicy.validateQrPayloadNoSensitiveData(payload))
        assertFalse(DocumentIdCardPolicy.validateQrPayloadNoSensitiveData("medstaff-verify:MSID-123456789012345678"))
        assertFalse(DocumentIdCardPolicy.validateQrPayloadNoSensitiveData("aadhaar=123456789012"))
        assertFalse(DocumentIdCardPolicy.validateQrPayloadNoSensitiveData("hospitals/a/employees/b"))

        val matrix = QrCodeGenerator.encodeToBooleanMatrix(payload, 64)
        assertTrue(matrix.isNotEmpty() && matrix[0].isNotEmpty())
        assertEquals("MedStaff_ID_EMP-TST1-AB12CD.pdf", DocumentIdCardPolicy.buildIdCardPdfFilename(sampleEmployee.employeeCode))
    }

    @Test
    fun sparkStorageAdapterReportsPendingStorageHonestly() = runBlocking {
        val repo = SparkPendingStorageRepository()
        assertFalse(repo.isRemoteStorageConfigured)
        val status = repo.stageLocalDocument(
            "doc_1",
            DocumentFileMetadata("doc.pdf", "pdf", "application/pdf", 1024L, "content://picker/1"),
        )
        assertEquals(DocumentStorageStatus.PENDING_STORAGE, status)
        assertNotNull(repo.getLocalUriForCurrentSession("doc_1"))
        repo.clearLocalUri("doc_1")
        assertNull(repo.getLocalUriForCurrentSession("doc_1"))
    }

    @Test
    fun dashboardStatsComputeAllSixCountsAccurately() {
        val docs = listOf(
            sampleDoc,
            sampleDoc.copy(id = "d2", verificationStatus = "VERIFIED", storageStatus = "NONE"),
            sampleDoc.copy(id = "d3", verificationStatus = "REJECTED", storageStatus = "PENDING_STORAGE"),
            sampleDoc.copy(id = "d4", verificationStatus = "ARCHIVED", archived = true, storageStatus = "NONE"),
        )
        val s = DocumentDashboardStats.fromDocuments(docs)
        assertEquals(4, s.totalDocuments)
        assertEquals(1, s.pendingVerification)
        assertEquals(1, s.verifiedDocuments)
        assertEquals(1, s.rejectedDocuments)
        assertEquals(1, s.archivedDocuments)
        assertEquals(2, s.pendingStorageUploads)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pdfGeneratorRendersCr80FrontAndBackPagesWithQr() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val token = DocumentIdCardPolicy.generateOpaqueQrToken()
        val card = EmployeeIdCard(
            id = "current",
            hospitalId = sampleHospital.id,
            employeeId = sampleEmployee.id,
            employeeUserId = sampleEmployee.userId,
            employeeCode = sampleEmployee.employeeCode,
            verificationToken = token,
            qrPayload = DocumentIdCardPolicy.buildQrPayload(token),
            cardStatus = "ACTIVE",
            qrVerificationState = "NOT_CONFIGURED",
            issuedAtIso = "2026-12-25",
            issuedByUid = "uid_admin",
        )
        // Robolectric stubs android.graphics.pdf.PdfDocument.nativeCreateDocument() -> 0L,
        // so verify the exact CR80 front/back Canvas & QR bitmap render pipeline used by writePdf().
        val (front, back) = IdCardPdfGenerator.renderPagesToBitmaps(
            context,
            IdCardPdfGenerator.CardRenderData(sampleHospital, sampleEmployee, "ICU", "Senior Nurse", card),
        )
        assertEquals(IdCardPdfGenerator.CARD_WIDTH_PT, front.width)
        assertEquals(IdCardPdfGenerator.CARD_HEIGHT_PT, front.height)
        assertEquals(IdCardPdfGenerator.CARD_WIDTH_PT, back.width)
        assertEquals(IdCardPdfGenerator.CARD_HEIGHT_PT, back.height)
        assertTrue(front.getPixel(10, 10) != 0)
        assertTrue(back.getPixel(10, 10) != 0)
    }

    @Test
    fun composeScreensRenderDashboardDetailAndFlippableIdCard() {
        val token = DocumentIdCardPolicy.generateOpaqueQrToken()
        val card = EmployeeIdCard(
            id = "current",
            hospitalId = sampleHospital.id,
            employeeId = sampleEmployee.id,
            employeeUserId = sampleEmployee.userId,
            employeeCode = sampleEmployee.employeeCode,
            verificationToken = token,
            qrPayload = DocumentIdCardPolicy.buildQrPayload(token),
            cardStatus = "ACTIVE",
            qrVerificationState = "NOT_CONFIGURED",
            issuedAtIso = "2026-12-25",
            issuedByUid = "uid_admin",
        )

        composeRule.setContent {
            MedStaffTheme {
                DigitalIdCardScreen(
                    hospital = sampleHospital,
                    employee = sampleEmployee,
                    departmentName = "ICU",
                    designationName = "Senior Nurse",
                    idCard = card,
                    canManage = true,
                    isBusy = false,
                    qrPreview = QrVerificationPreview(
                        employeeCode = sampleEmployee.employeeCode,
                        employeeName = sampleEmployee.fullName,
                        hospitalName = sampleHospital.name,
                        employmentStatus = "ACTIVE",
                        cardValidityStatus = "ACTIVE",
                        verificationBackendStatus = "NOT_CONFIGURED",
                    ),
                    onGenerateOrRotateQr = {},
                    onStatusMessage = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("digital_id_card_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("id_qr_not_configured_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("id_card_front").assertIsDisplayed()
        composeRule.onNodeWithTag("id_card_list").performScrollToNode(hasTestTag("id_card_flip_button"))
        composeRule.onNodeWithTag("id_card_flip_button").performClick()
        composeRule.onNodeWithTag("id_card_list").performScrollToNode(hasTestTag("id_card_back"))
        composeRule.onNodeWithTag("id_card_back").assertIsDisplayed()
    }

    @Test
    fun composeDocumentDashboardAndEmployeeReadOnlyDetailRender() {
        composeRule.setContent {
            MedStaffTheme {
                DocumentDashboardScreen(
                    title = "Employee Documents",
                    documentsState = UiState.Success(listOf(sampleDoc)),
                    filteredDocuments = listOf(sampleDoc),
                    stats = DocumentDashboardStats.fromDocuments(listOf(sampleDoc)),
                    searchQuery = "",
                    selectedFilter = DocumentFilter.ALL,
                    selectedCategory = null,
                    canManage = true,
                    showStats = true,
                    employeesForAdd = listOf(sampleEmployee),
                    onSearchChanged = {},
                    onFilterSelected = {},
                    onCategorySelected = {},
                    onAddDocumentForEmployee = {},
                    onDocumentClicked = {},
                    onRetryClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("document_dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("document_dashboard_list").performScrollToNode(hasTestTag("doc_card_doc_01"))
        composeRule.onNodeWithTag("doc_card_doc_01").assertIsDisplayed()
    }

    @Test
    fun composeEmployeeReadOnlyDetailHidesVerifyAndArchiveActions() {
        composeRule.setContent {
            MedStaffTheme {
                DocumentDetailScreen(
                    document = sampleDoc,
                    historyState = UiState.Success(emptyList()),
                    canManage = false,
                    isSelfEmployee = true,
                    isBusy = false,
                    onEditClicked = {},
                    onReviewRequested = { _, _ -> },
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("document_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("doc_verify_button").assertDoesNotExist()
        composeRule.onNodeWithTag("doc_archive_button").assertDoesNotExist()
    }
}
