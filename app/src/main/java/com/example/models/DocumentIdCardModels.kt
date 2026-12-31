package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class DocumentCategory(
    val label: String,
    val isSensitive: Boolean = false,
) {
    AADHAAR_CARD("Aadhaar Card", isSensitive = true),
    PAN_CARD("PAN Card", isSensitive = true),
    PASSPORT("Passport", isSensitive = true),
    DRIVING_LICENSE("Driving License", isSensitive = true),
    EDUCATION_CERTIFICATES("Education Certificates"),
    EXPERIENCE_CERTIFICATES("Previous Employment / Experience Certificates"),
    JOINING_LETTER("Joining Letter"),
    APPOINTMENT_LETTER("Appointment Letter"),
    OFFER_LETTER("Offer Letter"),
    ADDRESS_PROOF("Address Proof"),
    BANK_DETAILS_DOCUMENT("Bank Details Document", isSensitive = true),
    MEDICAL_CERTIFICATE("Medical Certificate", isSensitive = true),
    OTHER_DOCUMENTS("Other Documents");

    companion object {
        fun fromRaw(raw: String?): DocumentCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER_DOCUMENTS
    }
}

@Keep
enum class DocumentVerificationStatus(val label: String) {
    PENDING("Pending"),
    VERIFIED("Verified"),
    REJECTED("Rejected"),
    ARCHIVED("Archived");

    companion object {
        fun fromRaw(raw: String?): DocumentVerificationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class DocumentStorageStatus(val label: String) {
    NONE("No File"),
    PENDING_STORAGE("PENDING_STORAGE");

    companion object {
        fun fromRaw(raw: String?): DocumentStorageStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

enum class DocumentFilter {
    ALL,
    PENDING,
    VERIFIED,
    REJECTED,
    ARCHIVED,
    PENDING_STORAGE,
}

/**
 * Employee document metadata stored at:
 * `/hospitals/{hospitalId}/employees/{employeeId}/documents/{documentId}`.
 *
 * Security invariants:
 * - NEVER stores raw Aadhaar/PAN/sensitive numbers — only `maskedDocumentNumber`.
 * - NEVER stores Base64 file contents or raw device file paths.
 * - Remote object upload is honestly marked `PENDING_STORAGE` until storage backend is configured.
 */
@Keep
@IgnoreExtraProperties
data class EmployeeDocument(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val category: String = DocumentCategory.OTHER_DOCUMENTS.name,
    val title: String = "",
    val maskedDocumentNumber: String? = null,
    val issueDateIso: String? = null,
    val expiryDateIso: String? = null,
    val uploadedDateIso: String = "",
    val uploadedByUid: String = "",
    val uploadedByLabel: String = "",
    val verificationStatus: String = DocumentVerificationStatus.PENDING.name,
    val verificationRemarks: String? = null,
    val verifiedByUid: String? = null,
    val verifiedAt: Timestamp? = null,
    val storageStatus: String = DocumentStorageStatus.NONE.name,
    val fileName: String? = null,
    val fileExtension: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long = 0L,
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedCategory(): DocumentCategory = DocumentCategory.fromRaw(category)
    fun parsedVerificationStatus(): DocumentVerificationStatus = DocumentVerificationStatus.fromRaw(verificationStatus)
    fun parsedStorageStatus(): DocumentStorageStatus = DocumentStorageStatus.fromRaw(storageStatus)
    fun isArchived(): Boolean = archived || parsedVerificationStatus() == DocumentVerificationStatus.ARCHIVED
}

@Keep
@IgnoreExtraProperties
data class DocumentVerificationHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val documentId: String = "",
    val previousStatus: String = "",
    val newStatus: String = "",
    val remarks: String? = null,
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EmployeeIdCard(
    @DocumentId val id: String = "current",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val verificationToken: String = "",
    val qrPayload: String = "",
    val cardStatus: String = "ACTIVE",
    val qrVerificationState: String = "NOT_CONFIGURED",
    val issuedAtIso: String = "",
    val validUntilIso: String? = null,
    val issuedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class DocumentFileMetadata(
    val fileName: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localUri: String,
)

data class DocumentDashboardStats(
    val totalDocuments: Int = 0,
    val pendingVerification: Int = 0,
    val verifiedDocuments: Int = 0,
    val rejectedDocuments: Int = 0,
    val archivedDocuments: Int = 0,
    val pendingStorageUploads: Int = 0,
) {
    companion object {
        fun fromDocuments(docs: List<EmployeeDocument>): DocumentDashboardStats =
            DocumentDashboardStats(
                totalDocuments = docs.size,
                pendingVerification = docs.count { !it.isArchived() && it.parsedVerificationStatus() == DocumentVerificationStatus.PENDING },
                verifiedDocuments = docs.count { !it.isArchived() && it.parsedVerificationStatus() == DocumentVerificationStatus.VERIFIED },
                rejectedDocuments = docs.count { !it.isArchived() && it.parsedVerificationStatus() == DocumentVerificationStatus.REJECTED },
                archivedDocuments = docs.count { it.isArchived() },
                pendingStorageUploads = docs.count { it.parsedStorageStatus() == DocumentStorageStatus.PENDING_STORAGE },
            )
    }
}

data class CreateDocumentInput(
    val hospitalId: String,
    val employeeId: String,
    val employeeCode: String,
    val employeeName: String,
    val employeeUserId: String,
    val category: DocumentCategory,
    val title: String,
    val rawDocumentNumber: String = "",
    val issueDateIso: String = "",
    val expiryDateIso: String = "",
    val fileMetadata: DocumentFileMetadata? = null,
)

data class UpdateDocumentInput(
    val category: DocumentCategory,
    val title: String,
    val rawDocumentNumber: String = "",
    val keepExistingMaskedNumber: Boolean = true,
    val issueDateIso: String = "",
    val expiryDateIso: String = "",
    val fileMetadata: DocumentFileMetadata? = null,
)

data class QrVerificationPreview(
    val employeeCode: String,
    val employeeName: String,
    val hospitalName: String,
    val employmentStatus: String,
    val cardValidityStatus: String,
    val verificationBackendStatus: String = "NOT_CONFIGURED",
)
