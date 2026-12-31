package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MedStaffLocalDatabase
import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.ConflictStrategy
import com.example.domain.usecase.SyncConflictPolicy
import com.example.domain.validation.TenantValidation
import com.example.domain.validation.ValidationResult
import com.example.models.AttendanceStatus
import com.example.models.LeaveStatus
import com.example.models.PayrollStatus
import com.example.models.SupportedLanguage
import com.example.models.UserRole
import com.example.repositories.RoomSyncQueueRepository
import com.example.repositories.SchemaRegistryRepository
import com.example.utils.IdGenerator
import com.example.utils.LocaleHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoundationArchitectureTest {

    @Test
    fun `app metadata and named firestore database id are configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("MedStaff HRMS", context.getString(R.string.app_name))
        val dbId = context.getString(R.string.firestore_database_id)
        assertTrue(dbId.isNotBlank())
        assertNotEquals("(default)", dbId)
    }

    @Test
    fun `english and marathi localization resources resolve properly`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val enContext = LocaleHelper.createLocalizedContext(base, SupportedLanguage.ENGLISH.code)
        val mrContext = LocaleHelper.createLocalizedContext(base, SupportedLanguage.MARATHI.code)

        assertEquals("Overview", enContext.getString(R.string.nav_overview))
        assertEquals("आढावा", mrContext.getString(R.string.nav_overview))
        assertEquals("Security", enContext.getString(R.string.nav_security))
        assertEquals("सुरक्षा", mrContext.getString(R.string.nav_security))
    }

    @Test
    fun `schema registry exposes all 11 required firestore collections`() {
        val names = SchemaRegistryRepository().getAllCollections().map { it.name }.toSet()
        val expected = setOf(
            "hospitals",
            "users",
            "departments",
            "designations",
            "employees",
            "attendance",
            "leave",
            "shifts",
            "payroll",
            "notifications",
            "auditLogs",
        )
        assertEquals(expected, names)
    }

    @Test
    fun `firestore paths isolate every hospital subcollection by hospitalId`() {
        val h1 = "hospital_a"
        val h2 = "hospital_b"
        assertEquals("hospitals/hospital_a/employees", FirestorePaths.employees(h1))
        assertNotEquals(FirestorePaths.payroll(h1), FirestorePaths.payroll(h2))
        assertEquals("hospitals/hospital_a/auditLogs", FirestorePaths.auditLogs(h1))
    }

    @Test
    fun `tenant validation matches security rule constraints`() {
        assertEquals(ValidationResult.Valid, TenantValidation.validateHospitalId("hosp_01-ab"))
        assertTrue(TenantValidation.validateHospitalId("bad id/path") is ValidationResult.Invalid)
        assertTrue(TenantValidation.validateHospitalId("") is ValidationResult.Invalid)
        assertEquals(
            ValidationResult.Valid,
            TenantValidation.validatePayrollMath(500000L, 100000L, 50000L, 550000L),
        )
        assertTrue(
            TenantValidation.validatePayrollMath(500000L, 100000L, 50000L, 999999L)
                is ValidationResult.Invalid,
        )
    }

    @Test
    fun `sync conflict policy produces safe strategies and idempotent keys`() {
        val policy = SyncConflictPolicy()
        val auditPlan = policy.createPlan("h1", "auditLogs", "log1", "CREATE", "op_1")
        assertEquals(ConflictStrategy.APPEND_ONLY_IMMUTABLE, auditPlan.strategy)
        assertTrue(IdGenerator.isSafeFirestoreId(auditPlan.idempotencyKey))

        val leavePlan = policy.createPlan("h1", "leave", "lv1", "UPDATE", "op_2")
        assertEquals(ConflictStrategy.TERMINAL_STATE_LOCK, leavePlan.strategy)
    }

    @Test
    fun `room sync queue ignores duplicate idempotency keys`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MedStaffLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = RoomSyncQueueRepository(db.syncQueueDao())
            val first = repo.enqueueIdempotent(
                hospitalId = "hosp_test",
                collectionName = "attendance",
                documentId = "att_001",
                operationType = "CREATE",
                payloadSummary = "check_in",
                existingClientOperationId = "fixed_op_001",
            )
            val duplicate = repo.enqueueIdempotent(
                hospitalId = "hosp_test",
                collectionName = "attendance",
                documentId = "att_001",
                operationType = "CREATE",
                payloadSummary = "check_in",
                existingClientOperationId = "fixed_op_001",
            )
            assertTrue(first)
            assertFalse(duplicate)
            assertEquals(1, repo.observePendingCount().first())
        } finally {
            db.close()
        }
    }

    @Test
    fun `domain enums safely fall back on unknown server values`() {
        assertEquals(UserRole.EMPLOYEE, UserRole.fromRaw("UNKNOWN_ROLE"))
        assertEquals(AttendanceStatus.PRESENT, AttendanceStatus.fromRaw("FUTURE_STATUS"))
        assertEquals(LeaveStatus.PENDING, LeaveStatus.fromRaw(null))
        assertEquals(PayrollStatus.DRAFT, PayrollStatus.fromRaw("INVALID"))
    }
}
