package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.AssignSubscriptionInput
import com.example.models.AuditOutcome
import com.example.models.Hospital
import com.example.models.HospitalSubscription
import com.example.models.PlanStatus
import com.example.models.PlatformAuditEventType
import com.example.models.SubscriptionAccessDecision
import com.example.models.SubscriptionConfig
import com.example.models.SubscriptionHistoryEntry
import com.example.models.SubscriptionMetrics
import com.example.models.SubscriptionOverviewItem
import com.example.models.SubscriptionPlan
import com.example.models.SubscriptionPlanInput
import com.example.models.SubscriptionStatus
import com.example.utils.IdGenerator
import com.example.utils.SecuritySanitizer
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface SubscriptionSchedulerApi {
    fun isConfigured(): Boolean
}

class UnconfiguredSubscriptionSchedulerApi : SubscriptionSchedulerApi {
    override fun isConfigured(): Boolean = false
}

interface SubscriptionRepository {
    fun isBackgroundSchedulerConfigured(): Boolean
    fun observePlans(): Flow<List<SubscriptionPlan>>
    fun observeHospitalSubscriptions(hospitalId: String): Flow<List<HospitalSubscription>>
    fun observeSubscriptionHistory(hospitalId: String): Flow<List<SubscriptionHistoryEntry>>
    fun observeSubscriptionConfig(): Flow<SubscriptionConfig?>

    suspend fun createPlan(input: SubscriptionPlanInput, actorLabel: String): Result<SubscriptionPlan>
    suspend fun updatePlan(planId: String, input: SubscriptionPlanInput, actorLabel: String): Result<Unit>
    suspend fun setPlanActive(planId: String, active: Boolean, actorLabel: String): Result<Unit>

    suspend fun saveSubscriptionConfig(
        defaultWarningDays: List<Long>,
        allowDuplicateActiveDefault: Boolean,
        actorLabel: String,
    ): Result<Unit>

    suspend fun assignSubscription(
        input: AssignSubscriptionInput,
        actorLabel: String,
    ): Result<HospitalSubscription>

    suspend fun updateSubscriptionStatus(
        hospitalId: String,
        subscriptionId: String,
        newStatus: SubscriptionStatus,
        cancellationEffectiveAt: Timestamp? = null,
        note: String? = null,
        eventType: PlatformAuditEventType? = null,
        actorLabel: String,
    ): Result<Unit>

    suspend fun extendOrRenewSubscription(
        hospitalId: String,
        subscriptionId: String,
        newExpiryAt: Timestamp,
        reactivateAsStatus: SubscriptionStatus,
        note: String?,
        isRenewal: Boolean,
        actorLabel: String,
    ): Result<Unit>

    suspend fun fetchAllSubscriptionOverviews(
        warningDaysOverride: List<Long>? = null,
        referenceTimeEpochMs: Long? = null,
    ): Result<List<SubscriptionOverviewItem>>

    suspend fun computeSubscriptionMetrics(
        warningDaysOverride: List<Long>? = null,
    ): Result<SubscriptionMetrics>

    suspend fun refreshExpiredSubscriptions(actorLabel: String): Result<Int>

    suspend fun evaluateHospitalAccess(hospitalId: String): Result<SubscriptionAccessDecision>

    suspend fun fetchServerTimeEpochMs(): Long
    suspend fun sendExpiryNotificationNotice(
        hospitalId: String,
        hospitalName: String,
        daysRemaining: Long,
        actorLabel: String,
    ): Result<String>
}

class FirebaseSubscriptionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val schedulerApi: SubscriptionSchedulerApi = UnconfiguredSubscriptionSchedulerApi(),
) : SubscriptionRepository {

    override fun isBackgroundSchedulerConfigured(): Boolean = schedulerApi.isConfigured()

    private suspend fun requireVerifiedSuperAdminUid(): String {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("Authenticated Super Admin session required.")
        val doc = db.document(FirestorePaths.superAdminDoc(uid)).get(Source.SERVER).await()
        if (!doc.exists() || doc.getBoolean("active") != true) {
            throw SecurityException("Super Admin authorization revalidation failed.")
        }
        return uid
    }

    /**
     * Resolves an authoritative server timestamp from Firestore by writing a lightweight
     * audit probe or reading the latest server-stamped event when needed.
     */
    override suspend fun fetchServerTimeEpochMs(): Long {
        return runCatching {
            val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return@runCatching System.currentTimeMillis()
            val probeId = "clock_${IdGenerator.newOperationId().take(12)}"
            val probeRef = db.document(FirestorePaths.platformAuditLogDoc(probeId))
            probeRef.set(
                mapOf(
                    "actorUid" to uid,
                    "actorIdentifierMasked" to "server-clock",
                    "eventType" to PlatformAuditEventType.SUBSCRIPTION_EXPIRY_REFRESHED.name,
                    "outcome" to AuditOutcome.INFO.name,
                    "reasonCode" to "SERVER_TIME_CHECK",
                    "clientOperationId" to IdGenerator.newOperationId(),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            val snap = probeRef.get(Source.SERVER).await()
            snap.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
        }.getOrElse { System.currentTimeMillis() }
    }

    private suspend fun writePlatformAudit(
        actorUid: String,
        actorLabel: String,
        eventType: PlatformAuditEventType,
        outcome: AuditOutcome,
        reasonCode: String,
        hospitalId: String? = null,
        subscriptionId: String? = null,
        previousStatus: String? = null,
        newStatus: String? = null,
    ) {
        val logId = "aud_${IdGenerator.newOperationId()}"
        val payload = mapOf(
            "actorUid" to actorUid,
            "actorIdentifierMasked" to SecuritySanitizer.maskIdentifier(actorLabel).ifBlank { "super-admin" },
            "eventType" to eventType.name,
            "outcome" to outcome.name,
            "reasonCode" to reasonCode.take(80),
            "hospitalId" to hospitalId,
            "subscriptionId" to subscriptionId,
            "previousStatus" to previousStatus,
            "newStatus" to newStatus,
            "clientOperationId" to IdGenerator.newOperationId(),
            "createdAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }
        db.document(FirestorePaths.platformAuditLogDoc(logId)).set(payload).await()
    }

    override fun observePlans(): Flow<List<SubscriptionPlan>> =
        db.collection(FirestorePaths.SUBSCRIPTION_PLANS)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    SubscriptionPlan::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.SUBSCRIPTION_PLANS)
                }
                throw error
            }

    override fun observeHospitalSubscriptions(hospitalId: String): Flow<List<HospitalSubscription>> =
        db.collection(FirestorePaths.subscriptions(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    HospitalSubscription::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.subscriptions(hospitalId))
                }
                throw error
            }

    override fun observeSubscriptionHistory(hospitalId: String): Flow<List<SubscriptionHistoryEntry>> =
        db.collection(FirestorePaths.subscriptionHistory(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    SubscriptionHistoryEntry::class.java,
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
                        FirestorePaths.subscriptionHistory(hospitalId),
                    )
                }
                throw error
            }

    override fun observeSubscriptionConfig(): Flow<SubscriptionConfig?> =
        db.document(FirestorePaths.subscriptionConfigDoc())
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(
                        SubscriptionConfig::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                } else {
                    null
                }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.subscriptionConfigDoc())
                }
                throw error
            }

    override suspend fun createPlan(
        input: SubscriptionPlanInput,
        actorLabel: String,
    ): Result<SubscriptionPlan> = try {
        val uid = requireVerifiedSuperAdminUid()
        val pricePaise = SubscriptionAccessPolicy.parseRupeesToPaise(input.priceRupeesInput)
            ?: throw IllegalArgumentException("Enter a valid non-negative INR price.")
        val code = input.planCode.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "")
        require(code.length in 2..32) { "Plan code must be 2–32 characters." }
        val name = input.name.trim()
        require(name.length in 2..100) { "Plan name must be 2–100 characters." }
        require(input.durationValue in 1L..3650L) { "Duration must be between 1 and 3650." }
        require(input.currency.equals("INR", ignoreCase = true)) { "Only INR currency is supported." }
        require(input.maxEmployees in 1L..1_000_000L) { "Max employees must be at least 1." }
        require(input.maxDepartments in 1L..10_000L) { "Max departments must be at least 1." }
        require(input.maxHrUsers in 1L..10_000L) { "Max HR users must be at least 1." }
        require(!input.trialAvailable || input.trialDurationDays in 1L..365L) {
            "Trial duration must be 1–365 days when trial is enabled."
        }
        val features = input.features.map { it.trim() }.filter { it.isNotEmpty() }.take(30)
        val warnings = input.expiryWarningDays.filter { it in 1L..365L }.distinct().sortedDescending().take(10)

        val planId = "plan_${IdGenerator.newOperationId().take(12)}"
        val payload = mapOf(
            "planCode" to code,
            "name" to name,
            "description" to input.description.trim().take(500),
            "durationValue" to input.durationValue,
            "durationUnit" to input.durationUnit.name,
            "pricePaise" to pricePaise,
            "currency" to "INR",
            "maxEmployees" to input.maxEmployees,
            "maxDepartments" to input.maxDepartments,
            "maxHrUsers" to input.maxHrUsers,
            "trialAvailable" to input.trialAvailable,
            "trialDurationDays" to if (input.trialAvailable) input.trialDurationDays else 0L,
            "features" to features,
            "status" to input.status.name,
            "active" to (input.status == PlanStatus.ACTIVE),
            "expiryWarningDays" to warnings,
            "createdByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.subscriptionPlanDoc(planId)).set(payload).await()
        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = PlatformAuditEventType.SUBSCRIPTION_PLAN_CREATED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "PLAN_CREATED_$code",
            newStatus = input.status.name,
        )
        Result.success(
            SubscriptionPlan(
                id = planId,
                planCode = code,
                name = name,
                description = input.description.trim(),
                durationValue = input.durationValue,
                durationUnit = input.durationUnit.name,
                pricePaise = pricePaise,
                currency = "INR",
                maxEmployees = input.maxEmployees,
                maxDepartments = input.maxDepartments,
                maxHrUsers = input.maxHrUsers,
                trialAvailable = input.trialAvailable,
                trialDurationDays = if (input.trialAvailable) input.trialDurationDays else 0L,
                features = features,
                status = input.status.name,
                active = (input.status == PlanStatus.ACTIVE),
                expiryWarningDays = warnings,
                createdByUid = uid,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, FirestorePaths.SUBSCRIPTION_PLANS)
        Result.failure(e)
    }

    override suspend fun updatePlan(
        planId: String,
        input: SubscriptionPlanInput,
        actorLabel: String,
    ): Result<Unit> = try {
        val uid = requireVerifiedSuperAdminUid()
        val pricePaise = SubscriptionAccessPolicy.parseRupeesToPaise(input.priceRupeesInput)
            ?: throw IllegalArgumentException("Enter a valid non-negative INR price.")
        val code = input.planCode.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "")
        require(code.length in 2..32) { "Plan code must be 2–32 characters." }
        val name = input.name.trim()
        require(name.length in 2..100) { "Plan name must be 2–100 characters." }
        require(input.durationValue in 1L..3650L) { "Duration must be between 1 and 3650." }
        require(input.maxEmployees in 1L..1_000_000L) { "Max employees must be at least 1." }
        require(input.maxDepartments in 1L..10_000L) { "Max departments must be at least 1." }
        require(input.maxHrUsers in 1L..10_000L) { "Max HR users must be at least 1." }
        val features = input.features.map { it.trim() }.filter { it.isNotEmpty() }.take(30)
        val warnings = input.expiryWarningDays.filter { it in 1L..365L }.distinct().sortedDescending().take(10)

        val ref = db.document(FirestorePaths.subscriptionPlanDoc(planId))
        val prev = ref.get(Source.SERVER).await()
        val prevStatus = prev.getString("status")

        ref.update(
            mapOf(
                "planCode" to code,
                "name" to name,
                "description" to input.description.trim().take(500),
                "durationValue" to input.durationValue,
                "durationUnit" to input.durationUnit.name,
                "pricePaise" to pricePaise,
                "currency" to "INR",
                "maxEmployees" to input.maxEmployees,
                "maxDepartments" to input.maxDepartments,
                "maxHrUsers" to input.maxHrUsers,
                "trialAvailable" to input.trialAvailable,
                "trialDurationDays" to if (input.trialAvailable) input.trialDurationDays else 0L,
                "features" to features,
                "status" to input.status.name,
                "active" to (input.status == PlanStatus.ACTIVE),
                "expiryWarningDays" to warnings,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = PlatformAuditEventType.SUBSCRIPTION_PLAN_UPDATED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "PLAN_UPDATED_$code",
            previousStatus = prevStatus,
            newStatus = input.status.name,
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.subscriptionPlanDoc(planId))
        Result.failure(e)
    }

    override suspend fun setPlanActive(
        planId: String,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit> = try {
        val uid = requireVerifiedSuperAdminUid()
        val ref = db.document(FirestorePaths.subscriptionPlanDoc(planId))
        val prev = ref.get(Source.SERVER).await()
        val prevStatus = prev.getString("status")
        val newStatus = if (active) PlanStatus.ACTIVE.name else PlanStatus.INACTIVE.name
        ref.update(
            mapOf(
                "active" to active,
                "status" to newStatus,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = if (active) PlatformAuditEventType.SUBSCRIPTION_PLAN_UPDATED else PlatformAuditEventType.SUBSCRIPTION_PLAN_DEACTIVATED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = if (active) "PLAN_ACTIVATED" else "PLAN_DEACTIVATED",
            previousStatus = prevStatus,
            newStatus = newStatus,
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.subscriptionPlanDoc(planId))
        Result.failure(e)
    }

    override suspend fun saveSubscriptionConfig(
        defaultWarningDays: List<Long>,
        allowDuplicateActiveDefault: Boolean,
        actorLabel: String,
    ): Result<Unit> = try {
        val uid = requireVerifiedSuperAdminUid()
        val sanitized = defaultWarningDays.filter { it in 1L..365L }.distinct().sortedDescending().take(10)
        db.document(FirestorePaths.subscriptionConfigDoc()).set(
            mapOf(
                "defaultWarningDays" to sanitized,
                "allowDuplicateActiveDefault" to allowDuplicateActiveDefault,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = PlatformAuditEventType.SUBSCRIPTION_WARNING_CONFIG_UPDATED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "WARNING_DAYS_${sanitized.joinToString("_").ifBlank { "NONE" }}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.subscriptionConfigDoc())
        Result.failure(e)
    }

    override suspend fun assignSubscription(
        input: AssignSubscriptionInput,
        actorLabel: String,
    ): Result<HospitalSubscription> = try {
        val uid = requireVerifiedSuperAdminUid()
        val startTs = SubscriptionAccessPolicy.parseIsoDateToStartOfDayUtc(input.startDateIso)
            ?: throw IllegalArgumentException("Enter a valid start date (YYYY-MM-DD).")
        val expiryTs = SubscriptionAccessPolicy.parseIsoDateToEndOfDayUtc(input.expiryDateIso)
            ?: throw IllegalArgumentException("Enter a valid expiry date (YYYY-MM-DD).")
        require(expiryTs.toDate().after(startTs.toDate())) {
            "Expiry date must be after start date."
        }
        val trialEndTs = if (input.enableTrial && !input.trialEndDateIso.isNullOrBlank()) {
            SubscriptionAccessPolicy.parseIsoDateToEndOfDayUtc(input.trialEndDateIso)
                ?: throw IllegalArgumentException("Enter a valid trial end date (YYYY-MM-DD).")
        } else {
            null
        }
        if (input.enableTrial && trialEndTs != null) {
            require(trialEndTs.toDate().after(startTs.toDate())) {
                "Trial end date must be after start date."
            }
        }

        // Authoritative plan read from server so price/currency/limits cannot be tampered with client-side.
        val planSnap = db.document(FirestorePaths.subscriptionPlanDoc(input.plan.id))
            .get(Source.SERVER).await()
        if (!planSnap.exists()) {
            throw IllegalArgumentException("Selected subscription plan no longer exists.")
        }
        val authPlan = planSnap.toObject(SubscriptionPlan::class.java)
            ?: throw IllegalArgumentException("Invalid subscription plan data.")
        require(authPlan.active) { "Cannot assign an inactive subscription plan." }

        val existingSubsSnap = db.collection(FirestorePaths.subscriptions(input.hospitalId))
            .get(Source.SERVER).await()
        val existingSubs = existingSubsSnap.toObjects(HospitalSubscription::class.java)
        val serverNowMs = fetchServerTimeEpochMs()
        if (SubscriptionAccessPolicy.hasActiveOrTrialOverlap(existingSubs, serverNowMs) &&
            !input.allowOverlapOverride
        ) {
            throw IllegalStateException(
                "This hospital already has an ACTIVE or TRIAL subscription. Enable overlap override explicitly or suspend/renew the existing subscription.",
            )
        }

        val subId = "sub_${IdGenerator.newOperationId().take(12)}"
        val historyId = "hist_${IdGenerator.newOperationId().take(12)}"
        val warnings = input.warningDays.filter { it in 1L..365L }.distinct().sortedDescending().take(10)
        val chosenStatus = if (input.enableTrial) SubscriptionStatus.TRIAL else input.initialStatus

        val subPayload = mapOf(
            "hospitalId" to input.hospitalId,
            "planId" to authPlan.id,
            "planNameSnapshot" to authPlan.name,
            "planPricePaiseSnapshot" to authPlan.pricePaise,
            "planCurrencySnapshot" to authPlan.currency,
            "maxEmployeesSnapshot" to authPlan.maxEmployees,
            "maxDepartmentsSnapshot" to authPlan.maxDepartments,
            "maxHrUsersSnapshot" to authPlan.maxHrUsers,
            "featuresSnapshot" to authPlan.features.take(30),
            "status" to chosenStatus.name,
            "startAt" to startTs,
            "expiryAt" to expiryTs,
            "trialEnabled" to input.enableTrial,
            "trialEndAt" to trialEndTs,
            "cancellationEffectiveAt" to null,
            "allowOverlapOverride" to input.allowOverlapOverride,
            "warningDays" to warnings,
            "internalNotes" to input.internalNotes.trim().take(500).ifBlank { null },
            "createdByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }

        val hospUpdate = mapOf(
            "activeSubscriptionId" to subId,
            "subscriptionPlanId" to authPlan.id,
            "subscriptionPlanName" to authPlan.name,
            "subscriptionStatus" to chosenStatus.name,
            "subscriptionStartAt" to startTs,
            "subscriptionExpiryAt" to expiryTs,
            "subscriptionCancelEffectiveAt" to null,
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        val historyPayload = mapOf(
            "hospitalId" to input.hospitalId,
            "subscriptionId" to subId,
            "actorUid" to uid,
            "actorIdentifierMasked" to SecuritySanitizer.maskIdentifier(actorLabel).ifBlank { "super-admin" },
            "action" to "SUBSCRIPTION_ASSIGNED",
            "previousStatus" to null,
            "newStatus" to chosenStatus.name,
            "note" to input.internalNotes.trim().take(400).ifBlank { "Assigned plan: ${authPlan.name}" },
            "clientOperationId" to IdGenerator.newOperationId(),
            "createdAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }

        db.runBatch { batch ->
            batch.set(db.document(FirestorePaths.subscriptionDoc(input.hospitalId, subId)), subPayload)
            batch.update(db.document(FirestorePaths.hospitalDoc(input.hospitalId)), hospUpdate)
            batch.set(db.document(FirestorePaths.subscriptionHistoryDoc(input.hospitalId, historyId)), historyPayload)
        }.await()

        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = PlatformAuditEventType.SUBSCRIPTION_ASSIGNED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "ASSIGNED_${authPlan.planCode}",
            hospitalId = input.hospitalId,
            subscriptionId = subId,
            previousStatus = null,
            newStatus = chosenStatus.name,
        )

        Result.success(
            HospitalSubscription(
                id = subId,
                hospitalId = input.hospitalId,
                planId = authPlan.id,
                planNameSnapshot = authPlan.name,
                planPricePaiseSnapshot = authPlan.pricePaise,
                planCurrencySnapshot = authPlan.currency,
                maxEmployeesSnapshot = authPlan.maxEmployees,
                maxDepartmentsSnapshot = authPlan.maxDepartments,
                maxHrUsersSnapshot = authPlan.maxHrUsers,
                featuresSnapshot = authPlan.features,
                status = chosenStatus.name,
                startAt = startTs,
                expiryAt = expiryTs,
                trialEnabled = input.enableTrial,
                trialEndAt = trialEndTs,
                allowOverlapOverride = input.allowOverlapOverride,
                warningDays = warnings,
                internalNotes = input.internalNotes.trim().ifBlank { null },
                createdByUid = uid,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, FirestorePaths.subscriptions(input.hospitalId))
        Result.failure(e)
    }

    override suspend fun updateSubscriptionStatus(
        hospitalId: String,
        subscriptionId: String,
        newStatus: SubscriptionStatus,
        cancellationEffectiveAt: Timestamp?,
        note: String?,
        eventType: PlatformAuditEventType?,
        actorLabel: String,
    ): Result<Unit> = try {
        val uid = requireVerifiedSuperAdminUid()
        val subRef = db.document(FirestorePaths.subscriptionDoc(hospitalId, subscriptionId))
        val prevSnap = subRef.get(Source.SERVER).await()
        if (!prevSnap.exists()) throw IllegalArgumentException("Subscription record not found.")
        val previousStatus = prevSnap.getString("status")

        val subUpdate = mutableMapOf<String, Any?>(
            "status" to newStatus.name,
            "cancellationEffectiveAt" to if (newStatus == SubscriptionStatus.CANCELLED) cancellationEffectiveAt else null,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (!note.isNullOrBlank()) {
            subUpdate["internalNotes"] = note.trim().take(500)
        }

        val hospUpdate = mapOf(
            "activeSubscriptionId" to subscriptionId,
            "subscriptionStatus" to newStatus.name,
            "subscriptionCancelEffectiveAt" to if (newStatus == SubscriptionStatus.CANCELLED) cancellationEffectiveAt else null,
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        val resolvedEvent = eventType ?: when (newStatus) {
            SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIAL -> PlatformAuditEventType.SUBSCRIPTION_ACTIVATED
            SubscriptionStatus.SUSPENDED -> PlatformAuditEventType.SUBSCRIPTION_SUSPENDED
            SubscriptionStatus.CANCELLED -> PlatformAuditEventType.SUBSCRIPTION_CANCELLED
            SubscriptionStatus.EXPIRED -> PlatformAuditEventType.SUBSCRIPTION_MARKED_EXPIRED
            SubscriptionStatus.PENDING -> PlatformAuditEventType.SUBSCRIPTION_ASSIGNED
        }

        val historyId = "hist_${IdGenerator.newOperationId().take(12)}"
        val historyPayload = mapOf(
            "hospitalId" to hospitalId,
            "subscriptionId" to subscriptionId,
            "actorUid" to uid,
            "actorIdentifierMasked" to SecuritySanitizer.maskIdentifier(actorLabel).ifBlank { "super-admin" },
            "action" to resolvedEvent.name,
            "previousStatus" to previousStatus,
            "newStatus" to newStatus.name,
            "note" to note?.trim()?.take(400)?.ifBlank { null },
            "clientOperationId" to IdGenerator.newOperationId(),
            "createdAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }

        db.runBatch { batch ->
            batch.update(subRef, subUpdate)
            batch.update(db.document(FirestorePaths.hospitalDoc(hospitalId)), hospUpdate)
            batch.set(db.document(FirestorePaths.subscriptionHistoryDoc(hospitalId, historyId)), historyPayload)
        }.await()

        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = resolvedEvent,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "${previousStatus ?: "NONE"}_TO_${newStatus.name}",
            hospitalId = hospitalId,
            subscriptionId = subscriptionId,
            previousStatus = previousStatus,
            newStatus = newStatus.name,
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.subscriptionDoc(hospitalId, subscriptionId))
        Result.failure(e)
    }

    override suspend fun extendOrRenewSubscription(
        hospitalId: String,
        subscriptionId: String,
        newExpiryAt: Timestamp,
        reactivateAsStatus: SubscriptionStatus,
        note: String?,
        isRenewal: Boolean,
        actorLabel: String,
    ): Result<Unit> = try {
        val uid = requireVerifiedSuperAdminUid()
        val subRef = db.document(FirestorePaths.subscriptionDoc(hospitalId, subscriptionId))
        val prevSnap = subRef.get(Source.SERVER).await()
        if (!prevSnap.exists()) throw IllegalArgumentException("Subscription record not found.")
        val startAt = prevSnap.getTimestamp("startAt")
        if (startAt != null && !newExpiryAt.toDate().after(startAt.toDate())) {
            throw IllegalArgumentException("New expiry date must be after the subscription start date.")
        }
        val previousStatus = prevSnap.getString("status")

        val eventType = if (isRenewal) {
            PlatformAuditEventType.SUBSCRIPTION_RENEWED
        } else {
            PlatformAuditEventType.SUBSCRIPTION_EXTENDED
        }

        val historyId = "hist_${IdGenerator.newOperationId().take(12)}"
        val historyPayload = mapOf(
            "hospitalId" to hospitalId,
            "subscriptionId" to subscriptionId,
            "actorUid" to uid,
            "actorIdentifierMasked" to SecuritySanitizer.maskIdentifier(actorLabel).ifBlank { "super-admin" },
            "action" to eventType.name,
            "previousStatus" to previousStatus,
            "newStatus" to reactivateAsStatus.name,
            "note" to note?.trim()?.take(400)?.ifBlank {
                "Updated expiry to ${SubscriptionAccessPolicy.formatTimestampToIsoUtc(newExpiryAt)}"
            },
            "clientOperationId" to IdGenerator.newOperationId(),
            "createdAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }

        db.runBatch { batch ->
            batch.update(
                subRef,
                mapOf(
                    "expiryAt" to newExpiryAt,
                    "status" to reactivateAsStatus.name,
                    "cancellationEffectiveAt" to null,
                    "internalNotes" to note?.trim()?.take(500)?.ifBlank { prevSnap.getString("internalNotes") },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.update(
                db.document(FirestorePaths.hospitalDoc(hospitalId)),
                mapOf(
                    "activeSubscriptionId" to subscriptionId,
                    "subscriptionStatus" to reactivateAsStatus.name,
                    "subscriptionExpiryAt" to newExpiryAt,
                    "subscriptionCancelEffectiveAt" to null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(db.document(FirestorePaths.subscriptionHistoryDoc(hospitalId, historyId)), historyPayload)
        }.await()

        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = eventType,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = if (isRenewal) "SUB_RENEWED" else "SUB_EXTENDED",
            hospitalId = hospitalId,
            subscriptionId = subscriptionId,
            previousStatus = previousStatus,
            newStatus = reactivateAsStatus.name,
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.subscriptionDoc(hospitalId, subscriptionId))
        Result.failure(e)
    }

    override suspend fun fetchAllSubscriptionOverviews(
        warningDaysOverride: List<Long>?,
        referenceTimeEpochMs: Long?,
    ): Result<List<SubscriptionOverviewItem>> = try {
        requireVerifiedSuperAdminUid()
        val nowMs = referenceTimeEpochMs ?: System.currentTimeMillis()
        val configWarningDays = warningDaysOverride ?: runCatching {
            db.document(FirestorePaths.subscriptionConfigDoc()).get().await()
                .toObject(SubscriptionConfig::class.java)?.defaultWarningDays
        }.getOrNull().orEmpty()

        val hospitalsSnap = db.collection(FirestorePaths.HOSPITALS).get().await()
        val results = mutableListOf<SubscriptionOverviewItem>()
        for (hDoc in hospitalsSnap.documents) {
            val hospital = hDoc.toObject(
                Hospital::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: continue
            val subsSnap = db.collection(FirestorePaths.subscriptions(hDoc.id))
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .await()
            val subs = subsSnap.toObjects(
                HospitalSubscription::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            val primarySub = subs.firstOrNull { it.id == hospital.activeSubscriptionId } ?: subs.firstOrNull() ?: continue
            val effective = SubscriptionAccessPolicy.resolveEffectiveStatus(
                rawStatus = primarySub.parsedStatus(),
                expiryAt = primarySub.expiryAt,
                cancellationEffectiveAt = primarySub.cancellationEffectiveAt,
                referenceTimeEpochMs = nowMs,
            )
            val days = SubscriptionAccessPolicy.computeDaysRemaining(primarySub.expiryAt, nowMs)
            val thresholdList = primarySub.warningDays.takeIf { it.isNotEmpty() } ?: configWarningDays
            val matched = SubscriptionAccessPolicy.matchedWarningThreshold(effective, days, thresholdList)
            results.add(
                SubscriptionOverviewItem(
                    hospitalId = hDoc.id,
                    hospitalName = hospital.name,
                    hospitalCity = hospital.city,
                    subscription = primarySub,
                    effectiveStatus = effective,
                    daysRemaining = days,
                    matchedWarningThresholdDays = matched,
                ),
            )
        }
        Result.success(results.sortedBy { it.subscription.expiryAt?.toDate()?.time ?: Long.MAX_VALUE })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, FirestorePaths.HOSPITALS)
        Result.failure(e)
    }

    override suspend fun computeSubscriptionMetrics(
        warningDaysOverride: List<Long>?,
    ): Result<SubscriptionMetrics> = fetchAllSubscriptionOverviews(warningDaysOverride).map { items ->
        SubscriptionMetrics(
            totalSubscriptions = items.size,
            activeSubscriptions = items.count { it.effectiveStatus == SubscriptionStatus.ACTIVE },
            trialSubscriptions = items.count { it.effectiveStatus == SubscriptionStatus.TRIAL },
            expiredSubscriptions = items.count { it.effectiveStatus == SubscriptionStatus.EXPIRED },
            suspendedSubscriptions = items.count { it.effectiveStatus == SubscriptionStatus.SUSPENDED },
            upcomingExpiries = items.count { it.matchedWarningThresholdDays != null },
        )
    }

    override suspend fun refreshExpiredSubscriptions(actorLabel: String): Result<Int> = try {
        val uid = requireVerifiedSuperAdminUid()
        val serverNowMs = fetchServerTimeEpochMs()
        val overviews = fetchAllSubscriptionOverviews(referenceTimeEpochMs = serverNowMs).getOrThrow()
        var markedCount = 0
        for (item in overviews) {
            val raw = item.subscription.parsedStatus()
            val shouldExpire = (raw == SubscriptionStatus.ACTIVE || raw == SubscriptionStatus.TRIAL) &&
                item.effectiveStatus == SubscriptionStatus.EXPIRED
            if (shouldExpire) {
                updateSubscriptionStatus(
                    hospitalId = item.hospitalId,
                    subscriptionId = item.subscription.id,
                    newStatus = SubscriptionStatus.EXPIRED,
                    note = "Marked EXPIRED via server-time Super Admin refresh.",
                    eventType = PlatformAuditEventType.SUBSCRIPTION_MARKED_EXPIRED,
                    actorLabel = actorLabel,
                ).getOrThrow()
                markedCount++
            }
        }
        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = PlatformAuditEventType.SUBSCRIPTION_EXPIRY_REFRESHED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "REFRESHED_MARKED_$markedCount",
        )
        Result.success(markedCount)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.HOSPITALS)
        Result.failure(e)
    }

    override suspend fun evaluateHospitalAccess(hospitalId: String): Result<SubscriptionAccessDecision> = try {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("Authenticated session required.")
        val isSuper = runCatching {
            val doc = db.document(FirestorePaths.superAdminDoc(uid)).get(Source.SERVER).await()
            doc.exists() && doc.getBoolean("active") == true
        }.getOrDefault(false)

        val hDoc = db.document(FirestorePaths.hospitalDoc(hospitalId)).get(Source.SERVER).await()
        if (!hDoc.exists()) {
            throw IllegalArgumentException("Hospital record not found.")
        }
        val hospital = hDoc.toObject(Hospital::class.java)
            ?: throw IllegalArgumentException("Invalid hospital record.")

        val activeSubId = hospital.activeSubscriptionId
        val sub = if (!activeSubId.isNullOrBlank()) {
            db.document(FirestorePaths.subscriptionDoc(hospitalId, activeSubId))
                .get(Source.SERVER).await()
                .toObject(HospitalSubscription::class.java)
        } else {
            null
        }

        val nowMs = if (isSuper) System.currentTimeMillis() else System.currentTimeMillis()
        val decision = SubscriptionAccessPolicy.evaluateHospitalAccess(
            hospital = hospital,
            subscription = sub,
            isSuperAdmin = isSuper,
            referenceTimeEpochMs = nowMs,
        )
        Result.success(decision)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, FirestorePaths.hospitalDoc(hospitalId))
        Result.failure(e)
    }

    override suspend fun sendExpiryNotificationNotice(
        hospitalId: String,
        hospitalName: String,
        daysRemaining: Long,
        actorLabel: String,
    ): Result<String> = try {
        val uid = requireVerifiedSuperAdminUid()
        val hDoc = db.document(FirestorePaths.hospitalDoc(hospitalId)).get(Source.SERVER).await()
        val targetUid = hDoc.getString("primaryAdminUid")?.takeIf { it.isNotBlank() }
        val statusMsg = if (targetUid != null) {
            val notifId = "notif_${IdGenerator.newOperationId().take(12)}"
            db.document("${FirestorePaths.notifications(hospitalId)}/$notifId").set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "userId" to targetUid,
                    "title" to "Subscription Expiry Notice",
                    "body" to "Subscription for $hospitalName expires in $daysRemaining day(s). Please contact Super Admin to renew.",
                    "category" to "SYSTEM",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            if (schedulerApi.isConfigured()) {
                "In-app expiry notice created and queued for push delivery."
            } else {
                "In-app expiry notice recorded. Automated FCM/background scheduler is PENDING_BACKEND."
            }
        } else {
            "Hospital Admin UID not provisioned yet (PENDING_BACKEND). Audit reminder recorded."
        }
        writePlatformAudit(
            actorUid = uid,
            actorLabel = actorLabel,
            eventType = PlatformAuditEventType.SUBSCRIPTION_EXPIRY_REFRESHED,
            outcome = AuditOutcome.INFO,
            reasonCode = "MANUAL_EXPIRY_NOTICE_${daysRemaining}D",
            hospitalId = hospitalId,
        )
        Result.success(statusMsg)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, FirestorePaths.notifications(hospitalId))
        Result.failure(e)
    }
}
