package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class JoiningStatus(val label: String) {
    PENDING("Pending"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    ON_HOLD("On Hold");

    companion object {
        fun fromRaw(raw: String?): JoiningStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class ProbationStatus(val label: String) {
    NOT_STARTED("Not Started"),
    IN_PROGRESS("In Progress"),
    CONFIRMATION_DUE("Confirmation Due"),
    EXTENDED("Extended"),
    CONFIRMED("Confirmed"),
    NOT_APPLICABLE("Not Applicable");

    companion object {
        fun fromRaw(raw: String?): ProbationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_STARTED
    }
}

@Keep
enum class ProbationReviewOutcome(val label: String) {
    RECOMMEND_CONFIRMATION("Recommend Confirmation"),
    RECOMMEND_EXTENSION("Recommend Extension"),
    NEEDS_FOLLOW_UP("Needs Follow-Up");

    companion object {
        fun fromRaw(raw: String?): ProbationReviewOutcome =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NEEDS_FOLLOW_UP
    }
}

@Keep
enum class JoiningNotificationCategory(val label: String) {
    PROBATION_REVIEW_UPCOMING("Upcoming Probation Review"),
    CONFIRMATION_DUE("Confirmation Due"),
    PROBATION_EXTENDED("Probation Extended"),
    EMPLOYEE_CONFIRMED("Employee Confirmed"),
    JOINING_CHECKLIST_PENDING("Joining Checklist Pending");
}

/**
 * Hospital-configured joining checklist template item stored at:
 * `/hospitals/{hospitalId}/joiningChecklistTemplates/{templateId}`.
 */
@Keep
@IgnoreExtraProperties
data class JoiningChecklistTemplate(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val title: String = "",
    val description: String = "",
    val required: Boolean = true,
    val linkedDocumentCategory: String? = null,
    val sortOrder: Int = 0,
    val active: Boolean = true,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * Per-employee joining checklist item stored at:
 * `/hospitals/{hospitalId}/joiningRecords/{recordId}/checklistItems/{itemId}`.
 */
@Keep
@IgnoreExtraProperties
data class JoiningChecklistItem(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val joiningRecordId: String = "",
    val employeeId: String = "",
    val templateId: String? = null,
    val title: String = "",
    val required: Boolean = true,
    val completed: Boolean = false,
    val linkedDocumentCategory: String? = null,
    val linkedDocumentId: String? = null,
    val linkedDocumentTitle: String? = null,
    val remarks: String? = null,
    val completedByUid: String? = null,
    val completedAtIso: String? = null,
    val sortOrder: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * Canonical per-employee joining record stored at:
 * `/hospitals/{hospitalId}/joiningRecords/{employeeId}`.
 * Using `employeeId` as document ID prevents duplicate joining records.
 */
@Keep
@IgnoreExtraProperties
data class JoiningRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val joiningDateIso: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employmentType: String = EmploymentType.PERMANENT.name,
    val reportingManagerId: String? = null,
    val reportingManagerName: String? = null,
    val probationApplicable: Boolean = true,
    val joiningStatus: String = JoiningStatus.PENDING.name,
    val joiningRemarks: String? = null,
    val checklistTotalCount: Int = 0,
    val checklistCompletedCount: Int = 0,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): JoiningStatus = JoiningStatus.fromRaw(joiningStatus)
    fun parsedEmploymentType(): EmploymentType = EmploymentType.fromRaw(employmentType)
    fun isChecklistPending(): Boolean = checklistTotalCount > 0 && checklistCompletedCount < checklistTotalCount
    fun checklistPendingCount(): Int = (checklistTotalCount - checklistCompletedCount).coerceAtLeast(0)
}

/**
 * Hospital-level configurable probation policy stored at:
 * `/hospitals/{hospitalId}/probationPolicies/default`.
 * Zero hardcoded hospital durations or rules.
 */
@Keep
@IgnoreExtraProperties
data class ProbationPolicy(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val probationApplicable: Boolean = true,
    val defaultDurationMonths: Int = 6,
    val maxExtensionMonths: Int = 6,
    val maxExtensionCount: Int = 2,
    val reminderDaysBeforeConfirmation: Int = 15,
    val reviewRequiredBeforeConfirmation: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * Per-employee probation tracking record stored at:
 * `/hospitals/{hospitalId}/probationRecords/{employeeId}`.
 * Original probation start date, duration, and expected confirmation date remain immutable once started.
 */
@Keep
@IgnoreExtraProperties
data class ProbationRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employmentType: String = EmploymentType.PERMANENT.name,
    val probationStartDateIso: String = "",
    val originalDurationMonths: Int = 0,
    val expectedConfirmationDateIso: String = "",
    val currentExpectedConfirmationDateIso: String = "",
    val status: String = ProbationStatus.NOT_STARTED.name,
    val extensionCount: Int = 0,
    val currentExtensionMonths: Int = 0,
    val totalExtensionMonths: Int = 0,
    val lastReviewDateIso: String? = null,
    val nextReviewDateIso: String? = null,
    val finalConfirmationDateIso: String? = null,
    val confirmationLetterDocumentId: String? = null,
    val confirmationLetterTitle: String? = null,
    val remarks: String? = null,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): ProbationStatus = ProbationStatus.fromRaw(status)
    fun parsedEmploymentType(): EmploymentType = EmploymentType.fromRaw(employmentType)
    fun isConfirmed(): Boolean = parsedStatus() == ProbationStatus.CONFIRMED
}

/**
 * Immutable append-only probation review entry stored at:
 * `/hospitals/{hospitalId}/probationRecords/{employeeId}/reviews/{reviewId}`.
 */
@Keep
@IgnoreExtraProperties
data class ProbationReviewEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val reviewDateIso: String = "",
    val outcome: String = ProbationReviewOutcome.NEEDS_FOLLOW_UP.name,
    val remarks: String = "",
    val nextReviewDateIso: String? = null,
    val reviewerUid: String = "",
    val reviewerRole: String = "",
    val reviewerLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun parsedOutcome(): ProbationReviewOutcome = ProbationReviewOutcome.fromRaw(outcome)
}

/**
 * Immutable append-only probation extension entry stored at:
 * `/hospitals/{hospitalId}/probationRecords/{employeeId}/extensions/{extensionId}`.
 */
@Keep
@IgnoreExtraProperties
data class ProbationExtensionEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val extensionNumber: Int = 1,
    val extensionDurationMonths: Int = 0,
    val extensionStartDateIso: String = "",
    val previousExpectedConfirmationDateIso: String = "",
    val newExpectedConfirmationDateIso: String = "",
    val reason: String = "",
    val reviewerRemarks: String? = null,
    val approvedByUid: String = "",
    val approvedByLabel: String = "",
    val approvalDateIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Immutable append-only confirmation record stored at:
 * `/hospitals/{hospitalId}/probationRecords/{employeeId}/confirmations/{confirmationId}`.
 */
@Keep
@IgnoreExtraProperties
data class ProbationConfirmationEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val confirmationDateIso: String = "",
    val remarks: String = "",
    val confirmationLetterDocumentId: String? = null,
    val confirmationLetterTitle: String? = null,
    val confirmedByUid: String = "",
    val confirmedByRole: String = "",
    val confirmedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Hospital-level non-PII aggregate stats stored at:
 * `/hospitals/{hospitalId}/joiningProbationStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class JoiningProbationDashboardStats(
    val totalNewJoinings: Int = 0,
    val joiningChecklistPending: Int = 0,
    val employeesOnProbation: Int = 0,
    val confirmationDue: Int = 0,
    val probationExtended: Int = 0,
    val confirmedEmployees: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class MonthlyJoiningProbationSummary(
    val yearMonth: String,
    val joiningsCount: Int,
    val confirmedCount: Int,
    val extendedCount: Int,
    val checklistPendingCount: Int,
)

data class JoiningReportFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val designationId: String? = null,
    val employmentType: EmploymentType? = null,
    val fromDateIso: String = "",
    val toDateIso: String = "",
    val probationStatus: ProbationStatus? = null,
)

data class CreateJoiningRecordInput(
    val employee: Employee,
    val joiningDateIso: String,
    val departmentId: String,
    val designationId: String,
    val employmentType: EmploymentType,
    val reportingManagerId: String = "",
    val reportingManagerName: String = "",
    val probationApplicable: Boolean,
    val joiningStatus: JoiningStatus,
    val joiningRemarks: String = "",
    val probationDurationMonths: Int? = null,
)

data class ProbationReviewInput(
    val reviewDateIso: String,
    val outcome: ProbationReviewOutcome,
    val remarks: String,
    val nextReviewDateIso: String = "",
)

data class ProbationExtensionInput(
    val extensionDurationMonths: Int,
    val extensionStartDateIso: String,
    val reason: String,
    val reviewerRemarks: String = "",
    val approvalDateIso: String,
)

data class ProbationConfirmationInput(
    val confirmationDateIso: String,
    val remarks: String,
    val confirmationLetterDocumentId: String = "",
    val confirmationLetterTitle: String = "",
)

sealed interface JoiningNotificationState {
    data object NotConfiguredOnSpark : JoiningNotificationState
    data class InAppLogged(val message: String) : JoiningNotificationState
}
