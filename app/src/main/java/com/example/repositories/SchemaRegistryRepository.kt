package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.models.SchemaCollectionSpec

class SchemaRegistryRepository {
    fun getAllCollections(): List<SchemaCollectionSpec> = listOf(
        SchemaCollectionSpec(
            name = FirestorePaths.HOSPITALS,
            pathTemplate = "/hospitals/{hospitalId}",
            isolationScope = "Root tenant (Super Admin writes)",
            requiredFields = listOf(
                "hospitalCode", "name", "city", "state", "timezone",
                "active", "adminUids", "createdByUid", "createdAt", "updatedAt",
            ),
            optionalFields = listOf("registrationNumber"),
            securityHighlights = "Read: Super Admin or member of hospitalId. No branches modeled.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.USERS,
            pathTemplate = "/users/{userId}",
            isolationScope = "Server-governed RBAC binding",
            requiredFields = listOf(
                "uid", "email", "displayName", "role",
                "preferredLanguage", "active", "createdAt", "updatedAt",
            ),
            optionalFields = listOf("hospitalId", "employeeId", "fcmTokens"),
            securityHighlights = "Self cannot modify role, hospitalId, or active flag.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.DEPARTMENTS,
            pathTemplate = "/hospitals/{hospitalId}/departments/{departmentId}",
            isolationScope = "Hospital-isolated subcollection",
            requiredFields = listOf("hospitalId", "code", "name", "active", "createdAt", "updatedAt"),
            optionalFields = listOf("headEmployeeId"),
            securityHighlights = "Read: same hospital. Write: Hospital Admin / HR or Super Admin.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.DESIGNATIONS,
            pathTemplate = "/hospitals/{hospitalId}/designations/{designationId}",
            isolationScope = "Hospital-isolated subcollection",
            requiredFields = listOf("hospitalId", "code", "title", "departmentId", "gradeLevel", "active", "createdAt", "updatedAt"),
            optionalFields = emptyList(),
            securityHighlights = "Read: same hospital. Grade bounded 1..20.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.EMPLOYEES,
            pathTemplate = "/hospitals/{hospitalId}/employees/{employeeId}",
            isolationScope = "Hospital + Self PII isolation",
            requiredFields = listOf(
                "hospitalId", "userId", "employeeCode", "fullName",
                "departmentId", "designationId", "employmentStatus",
                "joiningDateIso", "createdAt", "updatedAt",
            ),
            optionalFields = listOf("email", "phone"),
            securityHighlights = "No public access. Read: self, same-hospital Admin/HR, or Super Admin.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.ATTENDANCE,
            pathTemplate = "/hospitals/{hospitalId}/attendance/{attendanceId}",
            isolationScope = "Hospital + Self isolation",
            requiredFields = listOf(
                "hospitalId", "employeeId", "userId", "attendanceDateIso",
                "status", "clientOperationId", "createdAt", "updatedAt",
            ),
            optionalFields = listOf("shiftId", "checkInAt", "checkOutAt"),
            securityHighlights = "Idempotent clientOperationId prevents duplicate offline check-ins.",
            supportsOfflineIdempotency = true,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.LEAVE,
            pathTemplate = "/hospitals/{hospitalId}/leave/{leaveId}",
            isolationScope = "Hospital + Self isolation",
            requiredFields = listOf(
                "hospitalId", "employeeId", "userId", "leaveType",
                "startDateIso", "endDateIso", "reason", "status",
                "clientOperationId", "createdAt", "updatedAt",
            ),
            optionalFields = listOf("reviewedByUid", "reviewNote"),
            securityHighlights = "Terminal state locked after APPROVED, REJECTED, or CANCELLED.",
            supportsOfflineIdempotency = true,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.SHIFTS,
            pathTemplate = "/hospitals/{hospitalId}/shifts/{shiftId}",
            isolationScope = "Hospital-isolated subcollection",
            requiredFields = listOf(
                "hospitalId", "name", "shiftCode", "startTimeLocal",
                "endTimeLocal", "overnight", "active", "createdAt", "updatedAt",
            ),
            optionalFields = listOf("departmentId"),
            securityHighlights = "Read: same hospital. Write: Hospital Admin / HR or Super Admin.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.PAYROLL,
            pathTemplate = "/hospitals/{hospitalId}/payroll/{payrollId}",
            isolationScope = "Restricted financial PII",
            requiredFields = listOf(
                "hospitalId", "employeeId", "userId", "periodMonth",
                "basicPayPaise", "allowancesPaise", "deductionsPaise",
                "netPayPaise", "currency", "status", "createdAt", "updatedAt",
            ),
            optionalFields = emptyList(),
            securityHighlights = "Net pay arithmetic enforced in rules; locked when PAID/LOCKED.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.NOTIFICATIONS,
            pathTemplate = "/hospitals/{hospitalId}/notifications/{notificationId}",
            isolationScope = "Hospital + Recipient isolation",
            requiredFields = listOf(
                "hospitalId", "userId", "title", "body",
                "category", "read", "createdAt", "updatedAt",
            ),
            optionalFields = emptyList(),
            securityHighlights = "Recipient may only toggle read + updatedAt. FCM-ready.",
            supportsOfflineIdempotency = false,
        ),
        SchemaCollectionSpec(
            name = FirestorePaths.AUDIT_LOGS,
            pathTemplate = "/hospitals/{hospitalId}/auditLogs/{logId}",
            isolationScope = "Append-only immutable trail",
            requiredFields = listOf(
                "hospitalId", "actorUid", "action", "entityType",
                "entityId", "summary", "clientOperationId", "createdAt",
            ),
            optionalFields = emptyList(),
            securityHighlights = "update & delete permanently denied for all client roles.",
            supportsOfflineIdempotency = true,
        ),
    )
}
