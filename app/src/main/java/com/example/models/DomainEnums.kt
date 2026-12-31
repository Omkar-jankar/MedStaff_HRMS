package com.example.models

import androidx.annotation.Keep

@Keep
enum class UserRole {
    SUPER_ADMIN,
    HOSPITAL_ADMIN,
    HR_MANAGER,
    EMPLOYEE;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: EMPLOYEE
    }
}

@Keep
enum class EmploymentStatus {
    ACTIVE,
    ON_LEAVE,
    SUSPENDED,
    RESIGNED,
    TERMINATED,
    EXITED;

    companion object {
        fun fromRaw(raw: String?): EmploymentStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

@Keep
enum class AttendanceStatus {
    PRESENT,
    ABSENT,
    HALF_DAY,
    ON_LEAVE,
    HOLIDAY;

    companion object {
        fun fromRaw(raw: String?): AttendanceStatus =
            entries.firstOrNull { it.name == raw } ?: PRESENT
    }
}

@Keep
enum class LeaveType {
    CASUAL,
    SICK,
    EARNED,
    MATERNITY,
    PATERNITY,
    UNPAID;

    companion object {
        fun fromRaw(raw: String?): LeaveType =
            entries.firstOrNull { it.name == raw } ?: CASUAL
    }
}

@Keep
enum class LeaveStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED;

    companion object {
        fun fromRaw(raw: String?): LeaveStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
enum class PayrollStatus {
    DRAFT,
    APPROVED,
    PAID,
    LOCKED;

    companion object {
        fun fromRaw(raw: String?): PayrollStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

@Keep
enum class NotificationCategory {
    ATTENDANCE,
    LEAVE,
    SHIFT,
    PAYROLL,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): NotificationCategory =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

@Keep
enum class SupportedLanguage(val code: String, val nativeLabel: String) {
    ENGLISH("en", "English"),
    MARATHI("mr", "मराठी");

    companion object {
        fun fromCode(code: String?): SupportedLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}
