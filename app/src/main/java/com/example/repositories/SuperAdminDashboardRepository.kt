package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.models.AuditOutcome
import com.example.models.PlatformAuditEventType
import com.example.models.PlatformAuditLog
import com.example.models.PlatformMetrics
import com.example.models.SecurityAlert
import com.example.models.SuperAdminLockInfo
import com.example.models.UserRole
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface SuperAdminDashboardRepository {
    suspend fun fetchPlatformMetrics(): Result<PlatformMetrics>
    suspend fun fetchSuperAdminLock(): Result<SuperAdminLockInfo?>
    fun observeRecentAuditLogs(limitCount: Long = 20): Flow<List<PlatformAuditLog>>
    fun observeSecurityAlerts(limitCount: Long = 20): Flow<List<SecurityAlert>>
    suspend fun acknowledgeAlert(alertId: String, actorLabel: String): Result<Unit>
}

class FirebaseSuperAdminDashboardRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val authRepository: SuperAdminAuthRepository,
    private val subscriptionRepository: SubscriptionRepository? = null,
) : SuperAdminDashboardRepository {

    private fun requireSuperAdminUid(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Authenticated Super Admin session required.")

    override suspend fun fetchPlatformMetrics(): Result<PlatformMetrics> = try {
        requireSuperAdminUid()
        // Query real documents only — never invent counts or dummy records.
        val hospitalsSnap = db.collection(FirestorePaths.HOSPITALS).get().await()
        var activeCount = 0
        var inactiveCount = 0
        var suspendedCount = 0
        for (doc in hospitalsSnap.documents) {
            val active = doc.getBoolean("active") ?: false
            val statusRaw = doc.getString("status")?.uppercase()
            when {
                statusRaw == "SUSPENDED" -> suspendedCount++
                active -> activeCount++
                else -> inactiveCount++
            }
        }

        val usersSnap = db.collection(FirestorePaths.USERS).get().await()
        val countedAdminKeys = mutableSetOf<String>()
        var hrCount = 0
        var employeeCount = 0
        for (doc in usersSnap.documents) {
            when (UserRole.fromRaw(doc.getString("role"))) {
                UserRole.HOSPITAL_ADMIN -> {
                    val key = doc.getString("email")?.trim()?.lowercase()
                        ?.takeIf { it.isNotEmpty() } ?: doc.id
                    countedAdminKeys.add(key)
                }
                UserRole.HR_MANAGER -> hrCount++
                UserRole.EMPLOYEE -> employeeCount++
                UserRole.SUPER_ADMIN -> Unit
            }
        }

        val adminIndexSnap = runCatching {
            db.collection(FirestorePaths.HOSPITAL_ADMIN_INDEX).get().await()
        }.getOrNull()
        adminIndexSnap?.documents?.forEach { doc ->
            val key = doc.getString("adminEmailLower")?.trim()?.lowercase()
                ?.takeIf { it.isNotEmpty() } ?: doc.id
            countedAdminKeys.add(key)
        }

        // Phase 6 & 8: Include hospital-scoped hrAccounts & employees counts without exposing PII
        var hrAccountDocsCount = 0
        var employeeDocsCount = 0
        for (hDoc in hospitalsSnap.documents) {
            val hHrSnap = runCatching {
                db.collection(FirestorePaths.hrAccounts(hDoc.id)).get().await()
            }.getOrNull()
            hrAccountDocsCount += hHrSnap?.size() ?: 0
            val hEmpSnap = runCatching {
                db.collection(FirestorePaths.employees(hDoc.id)).get().await()
            }.getOrNull()
            employeeDocsCount += hEmpSnap?.size() ?: 0
        }
        val effectiveHrCount = maxOf(hrCount, hrAccountDocsCount)
        val effectiveEmployeeCount = maxOf(employeeCount, employeeDocsCount)

        val subMetrics = subscriptionRepository?.computeSubscriptionMetrics()?.getOrNull()
            ?: com.example.models.SubscriptionMetrics()

        Result.success(
            PlatformMetrics(
                totalHospitals = hospitalsSnap.size(),
                activeHospitals = activeCount,
                inactiveHospitals = inactiveCount,
                suspendedHospitals = suspendedCount,
                totalHospitalAdmins = countedAdminKeys.size,
                totalHrUsers = effectiveHrCount,
                totalEmployees = effectiveEmployeeCount,
                subscriptionMetrics = subMetrics,
                hasLiveStats = true,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, FirestorePaths.HOSPITALS)
        Result.failure(e)
    }

    override suspend fun fetchSuperAdminLock(): Result<SuperAdminLockInfo?> = try {
        requireSuperAdminUid()
        val path = FirestorePaths.superAdminLockDoc()
        val doc = db.document(path).get().await()
        val lockInfo = if (doc.exists()) {
            doc.toObject(SuperAdminLockInfo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } else {
            null
        }
        Result.success(lockInfo)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, FirestorePaths.superAdminLockDoc())
        Result.failure(e)
    }

    override fun observeRecentAuditLogs(limitCount: Long): Flow<List<PlatformAuditLog>> =
        db.collection(FirestorePaths.PLATFORM_AUDIT_LOGS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    PlatformAuditLog::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(
                        fsErr ?: error,
                        OperationType.LIST,
                        FirestorePaths.PLATFORM_AUDIT_LOGS,
                    )
                }
                throw error
            }

    override fun observeSecurityAlerts(limitCount: Long): Flow<List<SecurityAlert>> =
        db.collection(FirestorePaths.SECURITY_ALERTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    SecurityAlert::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(
                        fsErr ?: error,
                        OperationType.LIST,
                        FirestorePaths.SECURITY_ALERTS,
                    )
                }
                throw error
            }

    override suspend fun acknowledgeAlert(alertId: String, actorLabel: String): Result<Unit> {
        val path = FirestorePaths.securityAlertDoc(alertId)
        return try {
            val uid = requireSuperAdminUid()
            require(alertId.isNotBlank()) { "Alert ID is required." }
            db.document(path).update(
                mapOf(
                    "acknowledged" to true,
                    "acknowledgedByUid" to uid,
                    "acknowledgedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = PlatformAuditEventType.SECURITY_ALERT_ACKNOWLEDGED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "ALERT_ACK_$alertId",
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
