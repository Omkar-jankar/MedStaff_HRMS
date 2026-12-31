package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val userId: String = "",
    val attendanceDateIso: String = "",
    val shiftId: String? = null,
    val status: String = AttendanceStatus.PRESENT.name,
    val checkInAt: Timestamp? = null,
    val checkOutAt: Timestamp? = null,
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): AttendanceStatus = AttendanceStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class LeaveRequest(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val userId: String = "",
    val leaveType: String = LeaveType.CASUAL.name,
    val startDateIso: String = "",
    val endDateIso: String = "",
    val reason: String = "",
    val status: String = LeaveStatus.PENDING.name,
    val reviewedByUid: String? = null,
    val reviewNote: String? = null,
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): LeaveType = LeaveType.fromRaw(leaveType)
    fun parsedStatus(): LeaveStatus = LeaveStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class Shift(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val shiftCode: String = "",
    val startTimeLocal: String = "",
    val endTimeLocal: String = "",
    val departmentId: String? = null,
    val overnight: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PayrollRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val userId: String = "",
    val periodMonth: String = "",
    val basicPayPaise: Long = 0L,
    val allowancesPaise: Long = 0L,
    val deductionsPaise: Long = 0L,
    val netPayPaise: Long = 0L,
    val currency: String = "INR",
    val status: String = PayrollStatus.DRAFT.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): PayrollStatus = PayrollStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val userId: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = NotificationCategory.SYSTEM.name,
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedCategory(): NotificationCategory = NotificationCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val actorUid: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)
