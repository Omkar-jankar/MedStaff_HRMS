package com.example.domain.usecase

import com.example.models.CreateDocumentInput
import com.example.models.DocumentCategory
import com.example.models.DocumentVerificationStatus
import com.example.models.EmployeeDocument
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.UserRole
import java.security.SecureRandom
import java.util.Locale

data class DocumentFileValidationResult(
    val isValid: Boolean,
    val normalizedExtension: String = "",
    val normalizedMimeType: String = "",
    val error: String? = null,
)

data class DocumentInputValidationResult(
    val isValid: Boolean,
    val titleError: String? = null,
    val documentNumberError: String? = null,
    val issueDateError: String? = null,
    val expiryDateError: String? = null,
)

data class VerificationTransitionResult(
    val isAllowed: Boolean,
    val error: String? = null,
)

/**
 * Pure domain security & validation engine for Phase 9:
 * - Sensitive document number masking (Aadhaar, PAN, Passport, DL, Bank, etc.)
 * - Strict file extension / MIME type / size validation (PDF, JPG, JPEG, PNG; <= 10 MB)
 * - Verification workflow enforcement (blocks self-verification, mandates rejection reason)
 * - Strict RBAC using existing `HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT`
 * - Opaque QR token generation & sensitive-data guardrail validation
 */
object DocumentIdCardPolicy {
    private val secureRandom = SecureRandom()
    const val MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L // 10 MB
    private val ALLOWED_EXTENSIONS = setOf("pdf", "jpg", "jpeg", "png")
    private val ALLOWED_MIME_TYPES = mapOf(
        "pdf" to "application/pdf",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
    )
    private const val TOKEN_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    private val FORBIDDEN_QR_KEYWORDS = listOf(
        "aadhaar", "aadhar", "pan", "salary", "password", "token=", "bearer",
        "firebase", "hospitals/", "employees/", "documents/", "content://", "file://",
    )

    fun maskDocumentNumber(category: DocumentCategory, raw: String): String? {
        val cleaned = raw.trim().replace(Regex("\\s+"), "")
        if (cleaned.isEmpty()) return null
        val alnum = cleaned.replace(Regex("[^A-Za-z0-9]"), "").uppercase(Locale.ROOT)
        if (alnum.isEmpty()) return null
        val last4 = if (alnum.length > 4) alnum.takeLast(4) else alnum
        return when (category) {
            DocumentCategory.AADHAAR_CARD -> "XXXX-XXXX-$last4"
            DocumentCategory.PAN_CARD -> if (alnum.length >= 5) "XXXXX${alnum.takeLast(5)}" else "XXXX$last4"
            DocumentCategory.BANK_DETAILS_DOCUMENT -> "XXXX-XXXX-$last4"
            DocumentCategory.PASSPORT,
            DocumentCategory.DRIVING_LICENSE,
            -> "XXXX-$last4"
            else -> if (alnum.length <= 4) "****$last4" else "${"X".repeat((alnum.length - 4).coerceAtMost(8))}$last4"
        }
    }

    /** Strips raw digit sequences / paths before writing to audit summaries or logs. */
    fun sanitizeForAudit(input: String): String =
        input.replace(Regex("\\b\\d{6,}\\b"), "[REDACTED]")
            .replace(Regex("(content|file)://\\S+", RegexOption.IGNORE_CASE), "[LOCAL_FILE]")
            .replace(Regex("[A-Z]{5}[0-9]{4}[A-Z]", RegexOption.IGNORE_CASE), "[REDACTED_PAN]")
            .take(240)

    fun validateFileSelection(
        fileName: String,
        mimeType: String?,
        sizeBytes: Long,
    ): DocumentFileValidationResult {
        val safeName = fileName.trim()
        if (safeName.isEmpty()) {
            return DocumentFileValidationResult(false, error = "Selected file name is missing.")
        }
        val ext = safeName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext !in ALLOWED_EXTENSIONS) {
            return DocumentFileValidationResult(
                false,
                error = "Unsupported file format. Only PDF, JPG, JPEG, and PNG are allowed.",
            )
        }
        val expectedMime = ALLOWED_MIME_TYPES[ext]!!
        val normMime = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val mimeMatches = normMime.isEmpty() ||
            normMime == expectedMime ||
            (ext in setOf("jpg", "jpeg") && normMime == "image/jpg")
        if (!mimeMatches) {
            return DocumentFileValidationResult(
                false,
                error = "File MIME type ($normMime) does not match .$ext extension.",
            )
        }
        if (sizeBytes <= 0L) {
            return DocumentFileValidationResult(false, error = "Selected file appears to be empty.")
        }
        if (sizeBytes > MAX_FILE_SIZE_BYTES) {
            return DocumentFileValidationResult(false, error = "File exceeds the 10 MB limit.")
        }
        return DocumentFileValidationResult(
            isValid = true,
            normalizedExtension = ext,
            normalizedMimeType = expectedMime,
        )
    }

    fun validateDocumentInput(
        title: String,
        rawDocumentNumber: String,
        issueDateIso: String,
        expiryDateIso: String,
    ): DocumentInputValidationResult {
        val titleErr = if (title.trim().length !in 2..120) {
            "Enter a document title (2–120 characters)."
        } else null
        val numErr = if (rawDocumentNumber.trim().length > 40) {
            "Document number cannot exceed 40 characters."
        } else null
        val issueErr = if (issueDateIso.isNotBlank() && !HrAccountPolicy.isValidJoiningDateIso(issueDateIso)) {
            "Enter a valid issue date (YYYY-MM-DD)."
        } else null
        val expiryErr = when {
            expiryDateIso.isNotBlank() && !HrAccountPolicy.isValidJoiningDateIso(expiryDateIso) ->
                "Enter a valid expiry date (YYYY-MM-DD)."
            issueDateIso.isNotBlank() && expiryDateIso.isNotBlank() && expiryDateIso.trim() < issueDateIso.trim() ->
                "Expiry date cannot be earlier than issue date."
            else -> null
        }
        return DocumentInputValidationResult(
            isValid = listOf(titleErr, numErr, issueErr, expiryErr).all { it == null },
            titleError = titleErr,
            documentNumberError = numErr,
            issueDateError = issueErr,
            expiryDateError = expiryErr,
        )
    }

    fun validateCreateInput(input: CreateDocumentInput): DocumentInputValidationResult =
        validateDocumentInput(input.title, input.rawDocumentNumber, input.issueDateIso, input.expiryDateIso)

    fun validateVerificationTransition(
        current: EmployeeDocument,
        targetStatus: DocumentVerificationStatus,
        remarks: String,
        callerUid: String,
    ): VerificationTransitionResult {
        if (callerUid.isBlank()) {
            return VerificationTransitionResult(false, "Authenticated reviewer session required.")
        }
        if (current.employeeUserId.isNotBlank() && callerUid == current.employeeUserId) {
            return VerificationTransitionResult(false, "Employees cannot verify or review their own documents.")
        }
        if (targetStatus == DocumentVerificationStatus.REJECTED && remarks.trim().length < 5) {
            return VerificationTransitionResult(false, "A rejection reason (at least 5 characters) is required.")
        }
        if (current.isArchived() && targetStatus != DocumentVerificationStatus.ARCHIVED) {
            return VerificationTransitionResult(false, "Archived document records cannot be reopened directly.")
        }
        return VerificationTransitionResult(true)
    }

    /**
     * Strict RBAC check reusing Phase 6 `HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT`.
     */
    fun canManageDocuments(
        callerRole: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        hrPermissions: HrPermissions? = null,
        hrAccountActive: Boolean = false,
    ): Boolean = HrAccountPolicy.hasOperationalPermission(
        callerRole = callerRole,
        callerHospitalId = callerHospitalId,
        targetHospitalId = targetHospitalId,
        hrPermissions = hrPermissions,
        permission = HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT,
        hrAccountActive = hrAccountActive,
    )

    fun generateOpaqueQrToken(): String {
        val sb = StringBuilder("MSID-")
        repeat(28) {
            sb.append(TOKEN_CHARS[secureRandom.nextInt(TOKEN_CHARS.length)])
        }
        return sb.toString()
    }

    fun buildQrPayload(opaqueToken: String): String {
        val clean = opaqueToken.trim()
        require(clean.startsWith("MSID-") && clean.length >= 20) {
            "QR verification token must be an opaque MSID token."
        }
        val payload = "medstaff-verify:$clean"
        require(validateQrPayloadNoSensitiveData(payload)) {
            "QR payload failed sensitive-data guardrail."
        }
        return payload
    }

    fun validateQrPayloadNoSensitiveData(payload: String): Boolean {
        val lower = payload.lowercase(Locale.ROOT)
        if (FORBIDDEN_QR_KEYWORDS.any { lower.contains(it) }) return false
        if (Regex("\\d{12,}").containsMatchIn(payload)) return false // Aadhaar-like 12+ digit sequence
        if (Regex("\\b[a-z]{5}[0-9]{4}[a-z]\\b").containsMatchIn(lower)) return false // PAN pattern
        return payload.startsWith("medstaff-verify:MSID-") && payload.length in 28..80
    }

    fun buildIdCardPdfFilename(employeeCode: String): String {
        val safe = employeeCode.replace(Regex("[^A-Za-z0-9_-]"), "_").take(40).ifBlank { "employee" }
        return "MedStaff_ID_$safe.pdf"
    }
}
