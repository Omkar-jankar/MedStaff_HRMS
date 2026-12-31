package com.example.core

import android.content.Context
import com.example.data.local.LanguagePreferences
import com.example.data.local.MedStaffLocalDatabase
import com.example.data.local.SuperAdminSessionStore
import com.example.data.local.UnifiedAuthSessionStore
import com.example.data.remote.EmployeeAccountProvisionApi
import com.example.data.remote.FirestoreProvider
import com.example.data.remote.SuperAdminAuthApi
import com.example.data.remote.SuperAdminAuthBackendClient
import com.example.data.remote.UnifiedAuthApi
import com.example.domain.usecase.SyncConflictPolicy
import com.example.domain.usecase.VerifyFoundationUseCase
import com.example.repositories.FirebaseFoundationRepository
import com.example.repositories.FirebaseHospitalManagementRepository
import com.example.repositories.FirebaseSubscriptionRepository
import com.example.repositories.FirebaseSuperAdminAuthRepository
import com.example.repositories.FirebaseSuperAdminDashboardRepository
import com.example.repositories.FirebaseUnifiedAuthRepository
import com.example.repositories.DocumentIdCardRepository
import com.example.repositories.DocumentStorageRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.FirebaseDocumentIdCardRepository
import com.example.repositories.FirebaseEmployeeManagementRepository
import com.example.repositories.FirebaseHrManagementRepository
import com.example.repositories.FirebaseJoiningProbationRepository
import com.example.repositories.FirebaseOrganizationRepository
import com.example.repositories.CalendarOffRepository
import com.example.repositories.DutyRosterRepository
import com.example.repositories.FirebaseCalendarOffRepository
import com.example.repositories.FirebaseDutyRosterRepository
import com.example.repositories.FirebaseShiftAssignmentRepository
import com.example.repositories.FirebaseShiftManagementRepository
import com.example.repositories.SparkPendingStorageRepository
import com.example.repositories.FoundationRepository
import com.example.repositories.HospitalManagementRepository
import com.example.repositories.HrManagementRepository
import com.example.repositories.JoiningProbationRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.RoomSyncQueueRepository
import com.example.repositories.SchemaRegistryRepository
import com.example.repositories.ShiftAssignmentRepository
import com.example.repositories.ShiftManagementRepository
import com.example.repositories.AttendanceCorrectionRepository
import com.example.repositories.AttendanceRepository
import com.example.repositories.FirebaseLeaveManagementRepository
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.FirebaseOvertimeManagementRepository
import com.example.repositories.OvertimeManagementRepository
import com.example.repositories.FirebaseOutdoorDutyManagementRepository
import com.example.repositories.OutdoorDutyManagementRepository
import com.example.repositories.FirebaseAttendanceCorrectionRepository
import com.example.repositories.FirebaseAttendanceRepository
import com.example.repositories.FirebaseStaffingReplacementRepository
import com.example.repositories.StaffingReplacementRepository
import com.example.repositories.SubscriptionRepository
import com.example.repositories.SuperAdminAuthRepository
import com.example.repositories.SuperAdminDashboardRepository
import com.example.repositories.SyncQueueRepository
import com.example.repositories.UnifiedAuthRepository
import com.example.services.AttendanceLocationProvider
import com.example.services.AuthSessionPreparation
import com.example.services.FusedAttendanceLocationProvider
import com.example.services.OfflineSyncScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val networkMonitor: NetworkMonitor = AndroidNetworkMonitor(appContext)
    val languagePreferences: LanguagePreferences = LanguagePreferences(appContext)
    val superAdminSessionStore: SuperAdminSessionStore = SuperAdminSessionStore(appContext)
    val unifiedAuthSessionStore: UnifiedAuthSessionStore = UnifiedAuthSessionStore(appContext)
    val localDatabase: MedStaffLocalDatabase = MedStaffLocalDatabase.getInstance(appContext)

    val firestore: FirebaseFirestore = FirestoreProvider.getDatabase(appContext)
    val firebaseAuth: FirebaseAuth = Firebase.auth

    val authSessionPreparation: AuthSessionPreparation = AuthSessionPreparation(firebaseAuth)
    private val backendClient: SuperAdminAuthBackendClient = SuperAdminAuthBackendClient()
    val superAdminAuthApi: SuperAdminAuthApi = backendClient
    val unifiedAuthApi: UnifiedAuthApi = backendClient
    val employeeAccountProvisionApi: EmployeeAccountProvisionApi = backendClient
    val superAdminAuthRepository: SuperAdminAuthRepository = FirebaseSuperAdminAuthRepository(
        db = firestore,
        auth = firebaseAuth,
        authApi = superAdminAuthApi,
        sessionStore = superAdminSessionStore,
    )
    val subscriptionRepository: SubscriptionRepository = FirebaseSubscriptionRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val unifiedAuthRepository: UnifiedAuthRepository = FirebaseUnifiedAuthRepository(
        db = firestore,
        auth = firebaseAuth,
        authApi = unifiedAuthApi,
        sessionStore = unifiedAuthSessionStore,
        subscriptionRepository = subscriptionRepository,
    )
    val superAdminDashboardRepository: SuperAdminDashboardRepository = FirebaseSuperAdminDashboardRepository(
        db = firestore,
        auth = firebaseAuth,
        authRepository = superAdminAuthRepository,
        subscriptionRepository = subscriptionRepository,
    )
    val hospitalManagementRepository: HospitalManagementRepository = FirebaseHospitalManagementRepository(
        db = firestore,
        auth = firebaseAuth,
        adminProvisionApi = backendClient,
        authRepository = superAdminAuthRepository,
    )
    val hrManagementRepository: HrManagementRepository = FirebaseHrManagementRepository(
        db = firestore,
        auth = firebaseAuth,
        hrProvisionApi = backendClient,
    )
    val organizationRepository: OrganizationRepository = FirebaseOrganizationRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val employeeManagementRepository: EmployeeManagementRepository = FirebaseEmployeeManagementRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val documentStorageRepository: DocumentStorageRepository = SparkPendingStorageRepository()
    val documentIdCardRepository: DocumentIdCardRepository = FirebaseDocumentIdCardRepository(
        db = firestore,
        auth = firebaseAuth,
        storageRepository = documentStorageRepository,
    )
    val joiningProbationRepository: JoiningProbationRepository = FirebaseJoiningProbationRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val shiftManagementRepository: ShiftManagementRepository = FirebaseShiftManagementRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val shiftAssignmentRepository: ShiftAssignmentRepository = FirebaseShiftAssignmentRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val calendarOffRepository: CalendarOffRepository = FirebaseCalendarOffRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val dutyRosterRepository: DutyRosterRepository = FirebaseDutyRosterRepository(
        db = firestore,
        auth = firebaseAuth,
        shiftAssignmentRepository = shiftAssignmentRepository,
    )
    val staffingReplacementRepository: StaffingReplacementRepository = FirebaseStaffingReplacementRepository(
        db = firestore,
        auth = firebaseAuth,
        shiftAssignmentRepository = shiftAssignmentRepository,
    )
    val attendanceLocationProvider: AttendanceLocationProvider = FusedAttendanceLocationProvider(appContext)
    val attendanceRepository: AttendanceRepository = FirebaseAttendanceRepository(
        db = firestore,
        auth = firebaseAuth,
        pendingDao = localDatabase.pendingAttendanceDao(),
    )
    val attendanceCorrectionRepository: AttendanceCorrectionRepository = FirebaseAttendanceCorrectionRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val leaveManagementRepository: LeaveManagementRepository = FirebaseLeaveManagementRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val overtimeManagementRepository: OvertimeManagementRepository = FirebaseOvertimeManagementRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val outdoorDutyManagementRepository: OutdoorDutyManagementRepository = FirebaseOutdoorDutyManagementRepository(
        db = firestore,
        auth = firebaseAuth,
    )
    val payrollManagementRepository: com.example.repositories.PayrollManagementRepository =
        com.example.repositories.FirebasePayrollManagementRepository(
            db = firestore,
            auth = firebaseAuth,
        )
    val salarySlipRepository: com.example.repositories.SalarySlipRepository =
        com.example.repositories.FirebaseSalarySlipRepository(
            db = firestore,
            auth = firebaseAuth,
        )
    val loanManagementRepository: com.example.repositories.LoanManagementRepository =
        com.example.repositories.FirebaseLoanManagementRepository(
            db = firestore,
            auth = firebaseAuth,
        )
    val exitManagementRepository: com.example.repositories.ExitManagementRepository =
        com.example.repositories.FirebaseExitManagementRepository(
            db = firestore,
            auth = firebaseAuth,
        )
    val essRepository: com.example.repositories.EssRepository =
        com.example.repositories.FirebaseEssRepository(
            db = firestore,
            auth = firebaseAuth,
            essCacheDao = localDatabase.essCacheDao(),
        )
    val adminDashboardRepository: com.example.repositories.AdminDashboardRepository =
        com.example.repositories.FirebaseAdminDashboardRepository(
            db = firestore,
            auth = firebaseAuth,
            cacheDao = localDatabase.adminDashboardCacheDao(),
        )
    val notificationCenterRepository: com.example.repositories.NotificationCenterRepository =
        com.example.repositories.FirebaseNotificationCenterRepository(
            db = firestore,
            auth = firebaseAuth,
            dao = localDatabase.notificationCenterDao(),
        )
    val reportsRepository: com.example.repositories.ReportsRepository =
        com.example.repositories.FirebaseReportsRepository(
            db = firestore,
            auth = firebaseAuth,
            dao = localDatabase.reportExportDao(),
        )
    val syncConflictPolicy: SyncConflictPolicy = SyncConflictPolicy()
    val syncQueueRepository: SyncQueueRepository = RoomSyncQueueRepository(
        dao = localDatabase.syncQueueDao(),
        conflictPolicy = syncConflictPolicy,
    )
    val schemaRegistryRepository: SchemaRegistryRepository = SchemaRegistryRepository()
    val foundationRepository: FoundationRepository = FirebaseFoundationRepository(
        context = appContext,
        firestore = firestore,
        auth = firebaseAuth,
        networkMonitor = networkMonitor,
    )
    val verifyFoundationUseCase: VerifyFoundationUseCase = VerifyFoundationUseCase(
        foundationRepository = foundationRepository,
        syncQueueRepository = syncQueueRepository,
    )
    val offlineSyncScheduler: OfflineSyncScheduler = OfflineSyncScheduler(
        networkMonitor = networkMonitor,
        syncQueueRepository = syncQueueRepository,
    )
}
