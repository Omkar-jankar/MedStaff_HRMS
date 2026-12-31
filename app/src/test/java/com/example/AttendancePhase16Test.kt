package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MedStaffLocalDatabase
import com.example.data.local.PendingAttendanceEntity
import com.example.data.local.PendingAttendanceQueueStatus
import com.example.domain.usecase.AttendancePolicy
import com.example.models.AttendanceLocationConfig
import com.example.models.AttendanceLocationFormInput
import com.example.models.AttendanceLocationStatus
import com.example.models.AttendanceRecordStatus
import com.example.models.AttendanceValidationStatus
import com.example.models.AttendanceWorkspaceTab
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.LocationReading
import com.example.models.OutdoorDutyFormInput
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyStatus
import com.example.models.SelfieUploadStatus
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.presentation.attendance.AdminAttendanceDashboardScreen
import com.example.presentation.attendance.AttendanceUiState
import com.example.presentation.attendance.EmployeeAttendanceScreen
import com.example.repositories.AttendanceCallerAccess
import com.example.ui.theme.MedStaffTheme
import com.google.firebase.Timestamp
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AttendancePhase16Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val baseNowMs = 1_798_000_000_000L

    private fun sampleLocation(
        lat: Double = 18.5204,
        lon: Double = 73.8567,
        radius: Int = 150,
        maxAccuracy: Int = 50,
        maxAgeSeconds: Int = 60,
        blockMock: Boolean = true,
        active: Boolean = true,
    ) = AttendanceLocationConfig(
        id = "loc_main",
        hospitalId = "H1",
        name = "Main Campus Gate",
        latitude = lat,
        longitude = lon,
        geofenceRadiusMeters = radius,
        maxAccuracyMeters = maxAccuracy,
        maxLocationAgeSeconds = maxAgeSeconds,
        requireLiveSelfie = true,
        blockMockLocations = blockMock,
        allowOutdoorDuty = true,
        hospitalTimezone = "Asia/Kolkata",
        status = if (active) AttendanceLocationStatus.ACTIVE.name else AttendanceLocationStatus.INACTIVE.name,
        active = active,
    )

    private fun sampleReading(
        lat: Double = 18.5204,
        lon: Double = 73.8567,
        accuracy: Float = 12f,
        ageSeconds: Long = 5L,
        isMock: Boolean = false,
    ) = LocationReading(
        latitude = lat,
        longitude = lon,
        accuracyMeters = accuracy,
        timestampEpochMs = baseNowMs - (ageSeconds * 1000L),
        isMockLocation = isMock,
        provider = "fused",
    )

    private fun sampleEmployee(
        id: String = "E1",
        hospitalId: String = "H1",
        active: Boolean = true,
    ) = Employee(
        id = id,
        employeeCode = "EMP-$id",
        hospitalId = hospitalId,
        fullName = "Staff $id",
        departmentId = "DEPT_ICU",
        employmentStatus = if (active) "ACTIVE" else "INACTIVE",
        active = active,
        userId = "uid_$id",
    )

    private fun istMs(dateTimeLocal: String): Long {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        return fmt.parse(dateTimeLocal)!!.time
    }

    @Test
    fun geofenceAcceptsInsideAndRejectsOutsideUnconfiguredStaleInaccurateMockAndClockSkew() {
        val loc = sampleLocation()

        // Valid inside geofence
        val ok = AttendancePolicy.evaluateGeofence(sampleReading(), listOf(loc), baseNowMs)
        assertTrue(ok.isValid)
        assertEquals("loc_main", ok.matchedLocation?.id)
        assertTrue((ok.distanceMeters ?: 999.0) < 1.0)

        // Unconfigured hospital
        val unconf = AttendancePolicy.evaluateGeofence(sampleReading(), emptyList(), baseNowMs)
        assertFalse(unconf.isValid)
        assertTrue(unconf.failureReason.orEmpty().contains("not configured", ignoreCase = true))

        // Inactive location treated as unconfigured
        val inactiveOnly = AttendancePolicy.evaluateGeofence(sampleReading(), listOf(loc.copy(active = false)), baseNowMs)
        assertFalse(inactiveOnly.isValid)

        // Outside geofence (~1.1 km north)
        val outside = AttendancePolicy.evaluateGeofence(sampleReading(lat = 18.5304), listOf(loc), baseNowMs)
        assertFalse(outside.isValid)
        assertTrue(outside.riskFlags.contains("OUTSIDE_GEOFENCE"))

        // Low GPS accuracy
        val lowAcc = AttendancePolicy.evaluateGeofence(sampleReading(accuracy = 120f), listOf(loc), baseNowMs)
        assertFalse(lowAcc.isValid)
        assertTrue(lowAcc.riskFlags.contains("LOW_ACCURACY"))

        // Stale GPS
        val stale = AttendancePolicy.evaluateGeofence(sampleReading(ageSeconds = 180L), listOf(loc), baseNowMs)
        assertFalse(stale.isValid)
        assertTrue(stale.riskFlags.contains("STALE_GPS"))

        // Future timestamp (clock skew tampering)
        val future = LocationReading(18.5204, 73.8567, 10f, baseNowMs + 120_000L, false, "fused")
        val skew = AttendancePolicy.evaluateGeofence(future, listOf(loc), baseNowMs)
        assertFalse(skew.isValid)
        assertTrue(skew.riskFlags.contains("FUTURE_GPS_TIMESTAMP"))

        // Invalid coordinates
        val badCoords = AttendancePolicy.evaluateGeofence(sampleReading(lat = 95.0, lon = 73.0), listOf(loc), baseNowMs)
        assertFalse(badCoords.isValid)

        // Mock location blocked + risk flag
        val mocked = AttendancePolicy.evaluateGeofence(sampleReading(isMock = true), listOf(loc), baseNowMs)
        assertFalse(mocked.isValid)
        assertTrue(mocked.riskFlags.contains("MOCK_LOCATION_DETECTED"))
        assertTrue(mocked.riskFlags.contains("MOCK_LOCATION_BLOCKED"))

        // Synthetic precision risk flag on allowed fix
        val synth = AttendancePolicy.evaluateGeofence(sampleReading(accuracy = 0.2f), listOf(loc), baseNowMs)
        assertTrue(synth.isValid)
        assertTrue(synth.riskFlags.contains("SYNTHETIC_PRECISION_RISK"))
    }

    @Test
    fun locationConfigValidationRejectsBadBoundsAndAcceptsValidInput() {
        assertTrue(
            AttendancePolicy.validateLocationConfig(
                AttendanceLocationFormInput(name = "", latitudeText = "18.5", longitudeText = "73.8", geofenceRadiusMetersText = "100"),
            ).isFailure,
        )
        assertTrue(
            AttendancePolicy.validateLocationConfig(
                AttendanceLocationFormInput(name = "Main Gate", latitudeText = "91", longitudeText = "73.8", geofenceRadiusMetersText = "100"),
            ).isFailure,
        )
        assertTrue(
            AttendancePolicy.validateLocationConfig(
                AttendanceLocationFormInput(name = "Main Gate", latitudeText = "18.5", longitudeText = "73.8", geofenceRadiusMetersText = "2"),
            ).isFailure,
        )
        val valid = AttendancePolicy.validateLocationConfig(
            AttendanceLocationFormInput(
                name = "Main Gate",
                addressLabel = "West Entry",
                latitudeText = "18.5204",
                longitudeText = "73.8567",
                geofenceRadiusMetersText = "150",
                maxAccuracyMetersText = "50",
                maxLocationAgeSecondsText = "60",
            ),
        )
        assertTrue(valid.isSuccess)
        assertEquals(150, valid.getOrNull()?.geofenceRadiusMeters)
    }

    @Test
    fun checkInCheckOutEligibilityEnforcesSequenceDuplicatesTenantAndLiveSelfie() {
        val emp = sampleEmployee()
        val otherHospEmp = sampleEmployee(hospitalId = "H2")
        val inactiveEmp = sampleEmployee(active = false)
        val existingCheckIn = GpsAttendanceRecord(
            id = "att_1",
            hospitalId = "H1",
            employeeId = "E1",
            attendanceDateIso = "2027-05-10",
            checkInTime = Timestamp(Date(baseNowMs)),
        )
        val existingBoth = existingCheckIn.copy(checkOutTime = Timestamp(Date(baseNowMs + 3_600_000L)))

        assertNotNull(AttendancePolicy.validateCheckInEligibility(null, "H1", null, true, true))
        assertNotNull(AttendancePolicy.validateCheckInEligibility(otherHospEmp, "H1", null, true, true))
        assertNotNull(AttendancePolicy.validateCheckInEligibility(inactiveEmp, "H1", null, true, true))
        assertNotNull(AttendancePolicy.validateCheckInEligibility(emp, "H1", existingCheckIn, true, true))
        assertNotNull(AttendancePolicy.validateCheckInEligibility(emp, "H1", null, false, true))
        assertNull(AttendancePolicy.validateCheckInEligibility(emp, "H1", null, true, true))

        assertNotNull(AttendancePolicy.validateCheckOutEligibility(emp, "H1", null, true, true))
        assertNotNull(AttendancePolicy.validateCheckOutEligibility(emp, "H1", existingBoth, true, true))
        assertNotNull(AttendancePolicy.validateCheckOutEligibility(emp, "H1", existingCheckIn, false, true))
        assertNull(AttendancePolicy.validateCheckOutEligibility(emp, "H1", existingCheckIn, true, true))

        // Gallery upload strictly rejected
        assertTrue(AttendancePolicy.rejectGalleryUploadMessage().contains("disabled", ignoreCase = true))
    }

    @Test
    fun overnightShiftResolutionLateArrivalAndDurationCalculation() {
        val nightShift = ShiftDefinition(
            id = "SH_NIGHT",
            hospitalId = "H1",
            shiftCode = "NGT",
            name = "Night Duty",
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            overnight = true,
            gracePeriodMinutes = 15,
            lateMarkThresholdMinutes = 1,
            halfDayWorkingHoursMinutes = 240,
            hospitalTimezone = "Asia/Kolkata",
        )
        val assign = ShiftAssignment(
            id = "A1",
            hospitalId = "H1",
            employeeId = "E1",
            shiftId = "SH_NIGHT",
            shiftCode = "NGT",
            shiftName = "Night Duty",
            startTimeLocal = "22:00",
            endTimeLocal = "06:00",
            overnight = true,
            startDateIso = "2027-05-10",
            endDateIso = "2027-05-10",
            status = "ACTIVE",
        )

        // Resolving next morning resolves previous day's overnight shift
        val (resolvedAssign, resolvedShift) = AttendancePolicy.resolveShiftForDate(
            assignments = listOf(assign),
            shifts = listOf(nightShift),
            employeeId = "E1",
            dateIso = "2027-05-11",
            timezoneId = "Asia/Kolkata",
        )
        assertEquals("A1", resolvedAssign?.id)
        assertEquals("SH_NIGHT", resolvedShift?.id)

        // Check in 22:25 (25m after start, 15m grace -> 10m late), check out 06:05 next morning (460m worked)
        val evalLate = AttendancePolicy.evaluateShiftTiming(
            checkInEpochMs = istMs("2027-05-10 22:25"),
            checkOutEpochMs = istMs("2027-05-11 06:05"),
            attendanceDateIso = "2027-05-10",
            shift = nightShift,
            assignment = assign,
            timezoneId = "Asia/Kolkata",
        )
        assertEquals(10, evalLate.lateMinutes)
        assertEquals(460, evalLate.workingMinutes)
        assertEquals(AttendanceRecordStatus.LATE, evalLate.suggestedStatus)

        // On-time full night shift
        val evalPresent = AttendancePolicy.evaluateShiftTiming(
            checkInEpochMs = istMs("2027-05-10 22:10"),
            checkOutEpochMs = istMs("2027-05-11 06:00"),
            attendanceDateIso = "2027-05-10",
            shift = nightShift,
            assignment = assign,
            timezoneId = "Asia/Kolkata",
        )
        assertEquals(0, evalPresent.lateMinutes)
        assertEquals(470, evalPresent.workingMinutes)
        assertEquals(AttendanceRecordStatus.PRESENT, evalPresent.suggestedStatus)

        // Short shift -> HALF_DAY
        val evalHalf = AttendancePolicy.evaluateShiftTiming(
            checkInEpochMs = istMs("2027-05-10 22:00"),
            checkOutEpochMs = istMs("2027-05-11 01:00"),
            attendanceDateIso = "2027-05-10",
            shift = nightShift,
            assignment = assign,
            timezoneId = "Asia/Kolkata",
        )
        assertEquals(180, evalHalf.workingMinutes)
        assertEquals(AttendanceRecordStatus.HALF_DAY, evalHalf.suggestedStatus)
    }

    @Test
    fun outdoorDutyValidationAndSelfApprovalPrevention() {
        assertNotNull(AttendancePolicy.validateOutdoorDutyForm(OutdoorDutyFormInput()))
        assertNull(
            AttendancePolicy.validateOutdoorDutyForm(
                OutdoorDutyFormInput(
                    dutyDateIso = "2027-05-12",
                    plannedStartLocal = "09:00",
                    plannedEndLocal = "17:00",
                    destination = "District PHC",
                    reason = "Vaccination camp",
                    workDescription = "Assist immunisation drive and reporting",
                ),
            ),
        )
        val pending = OutdoorDutyRequest(
            id = "odr_1",
            employeeUserId = "uid_emp1",
            status = OutdoorDutyStatus.PENDING.name,
        )
        assertFalse(AttendancePolicy.canReviewOutdoorDuty(pending, "uid_emp1"))
        assertTrue(AttendancePolicy.canReviewOutdoorDuty(pending, "uid_admin"))
        assertFalse(
            AttendancePolicy.canReviewOutdoorDuty(
                pending.copy(status = OutdoorDutyStatus.APPROVED.name),
                "uid_admin",
            ),
        )
    }

    @Test
    fun roomOfflineQueuePreventsDuplicateIdempotencyKeysAndFlagsStaleGps() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MedStaffLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.pendingAttendanceDao()
            val key = AttendancePolicy.makeIdempotencyKey("H1", "E1", "2027-05-10", "check_in")
            val entity = PendingAttendanceEntity(
                idempotencyKey = key,
                hospitalId = "H1",
                employeeId = "E1",
                userId = "uid_e1",
                actionType = "CHECK_IN",
                attendanceDateIso = "2027-05-10",
                latitude = 18.5204,
                longitude = 73.8567,
                accuracyMeters = 12f,
                gpsTimestampEpochMs = baseNowMs - 180_000L,
                maxLocationAgeSeconds = 60,
                note = "Queued offline",
                queueStatus = PendingAttendanceQueueStatus.PENDING_ONLINE_REVALIDATION.name,
                createdAtEpochMs = baseNowMs,
            )
            val firstId = dao.enqueueIfAbsent(entity)
            val duplicateId = dao.enqueueIfAbsent(entity)
            assertTrue(firstId > 0L)
            assertEquals(-1L, duplicateId)

            val pending = dao.getPendingForUser("H1", "uid_e1")
            assertEquals(1, pending.size)
            val ageSec = (baseNowMs - pending.first().gpsTimestampEpochMs) / 1000L
            assertTrue(ageSec > pending.first().maxLocationAgeSeconds)
            dao.updateStatus(pending.first().localId, PendingAttendanceQueueStatus.EXPIRED_STALE_GPS.name)
            assertTrue(dao.getPendingForUser("H1", "uid_e1").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun dashboardMetricsAndCsvFormulaSanitization() {
        val emps = listOf(sampleEmployee("E1"), sampleEmployee("E2"), sampleEmployee("E3", active = false))
        val records = listOf(
            GpsAttendanceRecord(
                id = "r1",
                employeeId = "E1",
                employeeCode = "EMP-E1",
                employeeName = "=SUM(A1:A2)",
                departmentName = "ICU",
                shiftName = "Morning",
                attendanceDateIso = "2027-05-10",
                checkInTime = Timestamp(Date(baseNowMs)),
                checkOutTime = Timestamp(Date(baseNowMs + 28_800_000L)),
                attendanceStatus = AttendanceRecordStatus.LATE.name,
                validationStatus = AttendanceValidationStatus.VALIDATED_BY_ADMIN.name,
                checkInSelfieStatus = SelfieUploadStatus.PENDING_STORAGE.name,
                lateMinutes = 12,
                workingMinutes = 480,
            ),
        )
        val metrics = AttendancePolicy.buildDashboardMetrics(
            employees = emps,
            recordsForDate = records,
            outdoorDutyRequests = listOf(OutdoorDutyRequest(id = "o1", status = OutdoorDutyStatus.PENDING.name)),
        )
        assertEquals(2, metrics.totalEmployees)
        assertEquals(1, metrics.presentToday)
        assertEquals(1, metrics.absentToday)
        assertEquals(1, metrics.lateToday)
        assertEquals(1, metrics.pendingOutdoorDuty)
        assertEquals(1, metrics.byDepartment["ICU"])
        assertEquals(1, metrics.byShift["Morning"])

        val csv = AttendancePolicy.buildAttendanceCsv(records)
        assertTrue(csv.contains("\"'=SUM(A1:A2)\""))
        assertTrue(csv.contains("PENDING_STORAGE"))
    }

    @Test
    fun employeeAttendanceScreenShowsUnconfiguredWarningAndSparkFreeNotice() {
        val state = AttendanceUiState(
            employeeOnlyMode = true,
            todayIso = "2027-05-10",
            selfEmployee = sampleEmployee(),
            locations = emptyList(),
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeAttendanceScreen(
                    state = state,
                    onSelectTab = {},
                    onStartCapture = {},
                    onSubmitPendingAction = {},
                    onUpdateOutdoorForm = {},
                    onCancelOutdoorDuty = {},
                    onDiscardOffline = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("att_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("att_location_unconfigured_card").assertIsDisplayed()
        composeRule.onAllNodesWithText("PENDING_BACKEND_VALIDATION", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("PENDING_STORAGE", substring = true)[0].assertIsDisplayed()
    }

    @Test
    fun adminAttendanceDashboardDisplaysMetricsAndTabs() {
        val state = AttendanceUiState(
            access = AttendanceCallerAccess(
                uid = "admin_1",
                role = UserRole.HOSPITAL_ADMIN,
                isAdmin = true,
                canManageAttendance = true,
                canManageOutdoorDuty = true,
            ),
            workspaceTab = AttendanceWorkspaceTab.DASHBOARD,
            employees = listOf(sampleEmployee("E1"), sampleEmployee("E2")),
            todayIso = "2027-05-10",
            allRecords = listOf(
                GpsAttendanceRecord(
                    id = "r1",
                    employeeId = "E1",
                    employeeCode = "EMP-E1",
                    employeeName = "Staff E1",
                    departmentName = "ICU",
                    shiftName = "Morning",
                    attendanceDateIso = "2027-05-10",
                    checkInTime = Timestamp(Date(baseNowMs)),
                    attendanceStatus = AttendanceRecordStatus.PENDING_VALIDATION.name,
                ),
            ),
        )
        composeRule.setContent {
            MedStaffTheme {
                AdminAttendanceDashboardScreen(
                    state = state,
                    isAdmin = true,
                    canManageAttendance = true,
                    canManageOutdoorDuty = true,
                    onSelectTab = {},
                    onUpdateFilter = {},
                    onReviewRecord = { _, _, _, _ -> },
                    onReviewOutdoorDuty = { _, _, _ -> },
                    onAddLocation = {},
                    onEditLocation = {},
                    onToggleLocationStatus = { _, _ -> },
                    onToggleAuditDialog = {},
                    onExportCsv = {},
                    onDismissCsv = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("att_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("att_admin_tab_records").assertIsDisplayed()
        composeRule.onNodeWithTag("att_admin_tab_locations").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("att_export_csv_button").assertIsDisplayed()
    }
}
