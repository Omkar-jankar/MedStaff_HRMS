package com.example.repositories

import com.example.data.local.CachedAnnouncementEntity
import com.example.data.local.CachedNotificationEntity
import com.example.data.local.NotificationCenterDao
import com.example.data.remote.FirestorePaths
import com.example.models.AnnouncementAudience
import com.example.models.AnnouncementAudienceFilter
import com.example.models.AnnouncementFormInput
import com.example.models.AnnouncementPriority
import com.example.models.AnnouncementReadReceipt
import com.example.models.AnnouncementStatus
import com.example.models.AnnouncementValidationResult
import com.example.models.AnnouncementValidator
import com.example.models.HospitalAnnouncement
import com.example.models.NotificationCallerAccess
import com.example.models.NotificationCenterCategory
import com.example.models.NotificationConstants
import com.example.models.NotificationDeduplicationHelper
import com.example.models.UnifiedNotificationItem
import com.example.utils.IdGenerator
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Date

data class AnnouncementPage(
    val items: List<HospitalAnnouncement>,
    val hasMore: Boolean,
    val lastCursor: DocumentSnapshot? = null,
)

interface NotificationCenterRepository {
    suspend fun loadCachedAnnouncements(hospitalId: String): List<HospitalAnnouncement>
    suspend fun fetchAnnouncementsPage(
        access: NotificationCallerAccess,
        afterCursor: DocumentSnapshot? = null,
        pageSize: Long = NotificationConstants.PAGE_SIZE,
    ): Result<AnnouncementPage>

    suspend fun saveAnnouncement(
        access: NotificationCallerAccess,
        input: AnnouncementFormInput,
        todayIso: String = LocalDate.now().toString(),
    ): Result<HospitalAnnouncement>

    suspend fun changeAnnouncementStatus(
        access: NotificationCallerAccess,
        announcementId: String,
        newStatus: AnnouncementStatus,
    ): Result<Unit>

    suspend fun deleteAnnouncement(
        access: NotificationCallerAccess,
        announcement: HospitalAnnouncement,
    ): Result<Unit>

    suspend fun fetchReadReceipts(
        access: NotificationCallerAccess,
        announcementId: String,
    ): Result<List<AnnouncementReadReceipt>>

    suspend fun loadCachedNotificationsForUser(
        hospitalId: String,
        userId: String,
    ): List<UnifiedNotificationItem>

    suspend fun syncEmployeeFeed(
        access: NotificationCallerAccess,
        todayIso: String = LocalDate.now().toString(),
    ): Result<List<UnifiedNotificationItem>>

    suspend fun markItemRead(
        access: NotificationCallerAccess,
        item: UnifiedNotificationItem,
        online: Boolean,
    ): Result<Unit>

    suspend fun markAllRead(
        access: NotificationCallerAccess,
        items: List<UnifiedNotificationItem>,
        online: Boolean,
    ): Result<Unit>

    suspend fun flushPendingReadSync(access: NotificationCallerAccess): Int

    suspend fun createIdempotentNotification(
        access: NotificationCallerAccess,
        recipientUid: String,
        eventKey: String,
        entityId: String,
        title: String,
        body: String,
        category: String,
    ): Result<String>
}

/**
 * Spark-Free Firebase + Room offline-first implementation of Phase 27 Notifications & Announcements.
 * Reuses existing `/hospitals/{hid}/announcements`, `/hospitals/{hid}/notifications`, and `/hospitals/{hid}/essAudit`.
 * Uses bounded one-shot `.get()` queries (no unnecessary persistent listeners).
 */
class FirebaseNotificationCenterRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val dao: NotificationCenterDao,
) : NotificationCenterRepository {

    override suspend fun loadCachedAnnouncements(hospitalId: String): List<HospitalAnnouncement> =
        withContext(Dispatchers.IO) {
            if (hospitalId.isBlank()) return@withContext emptyList()
            dao.getAnnouncements(hospitalId).mapNotNull { decodeAnnouncement(it.payloadJson) }
        }

    override suspend fun fetchAnnouncementsPage(
        access: NotificationCallerAccess,
        afterCursor: DocumentSnapshot?,
        pageSize: Long,
    ): Result<AnnouncementPage> = runCatching {
        require(access.hospitalId.isNotBlank()) { "Hospital context is missing." }
        var query: Query = db.collection(FirestorePaths.announcements(access.hospitalId))
        if (access.canManageAnnouncements) {
            query = query.orderBy("createdAt", Query.Direction.DESCENDING)
        } else {
            // Matches firestore.rules allow list constraint without requiring a composite index on Spark Free.
            query = query.whereEqualTo("status", AnnouncementStatus.PUBLISHED.name)
        }
        query = query.limit(pageSize)
        if (afterCursor != null && access.canManageAnnouncements) {
            query = query.startAfter(afterCursor)
        }
        val snap = query.get().await()
        val docs = snap.documents
        val parsed = docs.mapNotNull { it.toObject(HospitalAnnouncement::class.java) }
        val filtered = parsed
            .filter { AnnouncementAudienceFilter.isVisibleToCaller(it, access) }
            .sortedByDescending { it.publishAtEpochMs.takeIf { ts -> ts > 0L } ?: it.createdAt?.toDate()?.time ?: 0L }

        val nowMs = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            dao.upsertAnnouncements(
                filtered.map { ann ->
                    CachedAnnouncementEntity(
                        cacheKey = annCacheKey(access.hospitalId, ann.id),
                        hospitalId = access.hospitalId,
                        announcementId = ann.id,
                        payloadJson = encodeAnnouncement(ann),
                        status = ann.effectiveStatus(),
                        updatedAtEpochMs = nowMs,
                    )
                },
            )
        }

        AnnouncementPage(
            items = filtered,
            hasMore = docs.size.toLong() >= pageSize,
            lastCursor = docs.lastOrNull(),
        )
    }

    override suspend fun saveAnnouncement(
        access: NotificationCallerAccess,
        input: AnnouncementFormInput,
        todayIso: String,
    ): Result<HospitalAnnouncement> = runCatching {
        require(access.canManageAnnouncements) { "You do not have permission to manage announcements." }
        val uid = auth.currentUser?.uid.orEmpty().ifBlank { access.uid }
        require(uid.isNotBlank()) { "Please sign in to continue." }

        val validation = AnnouncementValidator.validate(input, todayIso)
        if (validation is AnnouncementValidationResult.Invalid) {
            throw IllegalArgumentException(validation.message)
        }

        val isEditing = !input.editingId.isNullOrBlank()
        val docId = if (isEditing) {
            input.editingId.trim()
        } else {
            "ann_${IdGenerator.newOperationId("ann").take(18)}"
        }
        val newStatus = if (input.publishNow) AnnouncementStatus.PUBLISHED else AnnouncementStatus.DRAFT
        val nowMs = System.currentTimeMillis()
        val expiryClean = input.expiryDateIso.trim().ifBlank { null }

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to access.hospitalId,
            "title" to input.title.trim(),
            "body" to input.body.trim(),
            "category" to input.category.key,
            "priority" to input.priority.name,
            "targetAudience" to input.audience.name,
            "targetDepartmentId" to if (input.audience == AnnouncementAudience.DEPARTMENT) input.targetDepartmentId?.trim() else null,
            "targetDepartmentName" to if (input.audience == AnnouncementAudience.DEPARTMENT) input.targetDepartmentName?.trim() else null,
            "targetEmployeeIds" to if (input.audience == AnnouncementAudience.SELECTED_EMPLOYEES) input.targetEmployeeIds.distinct() else emptyList<String>(),
            "targetUserIds" to if (input.audience == AnnouncementAudience.SELECTED_EMPLOYEES) input.targetUserIds.distinct() else emptyList<String>(),
            "publishAtEpochMs" to if (newStatus == AnnouncementStatus.PUBLISHED) nowMs else 0L,
            "expiryDateIso" to expiryClean,
            "status" to newStatus.name,
            "active" to (newStatus == AnnouncementStatus.PUBLISHED),
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        val ref = db.document(FirestorePaths.announcementDoc(access.hospitalId, docId))
        if (isEditing) {
            ref.update(payload.filterValues { it != null }.toMutableMap().apply {
                if (input.audience != AnnouncementAudience.DEPARTMENT) {
                    put("targetDepartmentId", FieldValue.delete())
                    put("targetDepartmentName", FieldValue.delete())
                }
                if (expiryClean == null) put("expiryDateIso", FieldValue.delete())
            }).await()
        } else {
            payload["createdByUid"] = uid
            payload["createdByLabel"] = access.displayLabel
            payload["readCount"] = 0
            payload["createdAt"] = FieldValue.serverTimestamp()
            ref.set(payload.filterValues { it != null }).await()
        }

        // Write lightweight append-only audit entry
        runCatching {
            val auditId = "aud_${IdGenerator.newOperationId("ntf").take(18)}"
            db.document(FirestorePaths.essAuditDoc(access.hospitalId, auditId)).set(
                mapOf(
                    "hospitalId" to access.hospitalId,
                    "actorUid" to uid,
                    "action" to when {
                        isEditing && newStatus == AnnouncementStatus.PUBLISHED -> "ANNOUNCEMENT_PUBLISHED"
                        isEditing -> "ANNOUNCEMENT_UPDATED"
                        newStatus == AnnouncementStatus.PUBLISHED -> "ANNOUNCEMENT_PUBLISHED"
                        else -> "ANNOUNCEMENT_DRAFT_SAVED"
                    },
                    "entityType" to "ANNOUNCEMENT",
                    "entityId" to docId,
                    "summary" to "${newStatus.name}: ${input.title.trim().take(80)}",
                    "clientOperationId" to IdGenerator.newOperationId("op"),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }

        // Spark-Free bounded fan-out ONLY for small targeted employee selections
        if (newStatus == AnnouncementStatus.PUBLISHED &&
            input.audience == AnnouncementAudience.SELECTED_EMPLOYEES &&
            input.targetUserIds.size in 1..NotificationConstants.MAX_FANOUT_RECIPIENTS
        ) {
            val batch = db.batch()
            input.targetUserIds.distinct().forEach { recipientUid ->
                val ntfId = NotificationDeduplicationHelper.buildStableNotificationId(
                    eventKey = "ann",
                    entityId = docId,
                    recipientUid = recipientUid,
                )
                val ntfRef = db.document("${FirestorePaths.notifications(access.hospitalId)}/$ntfId")
                batch.set(
                    ntfRef,
                    mapOf(
                        "hospitalId" to access.hospitalId,
                        "userId" to recipientUid,
                        "title" to input.title.trim().take(120),
                        "body" to input.body.trim().take(500),
                        "category" to mapToRulesNotificationCategory(input.category),
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            runCatching { batch.commit().await() }
        }

        val saved = HospitalAnnouncement(
            id = docId,
            hospitalId = access.hospitalId,
            title = input.title.trim(),
            body = input.body.trim(),
            category = input.category.key,
            priority = input.priority.name,
            targetAudience = input.audience.name,
            targetDepartmentId = if (input.audience == AnnouncementAudience.DEPARTMENT) input.targetDepartmentId else null,
            targetDepartmentName = if (input.audience == AnnouncementAudience.DEPARTMENT) input.targetDepartmentName else null,
            targetEmployeeIds = if (input.audience == AnnouncementAudience.SELECTED_EMPLOYEES) input.targetEmployeeIds.distinct() else emptyList(),
            targetUserIds = if (input.audience == AnnouncementAudience.SELECTED_EMPLOYEES) input.targetUserIds.distinct() else emptyList(),
            publishAtEpochMs = if (newStatus == AnnouncementStatus.PUBLISHED) nowMs else 0L,
            expiryDateIso = expiryClean,
            status = newStatus.name,
            active = newStatus == AnnouncementStatus.PUBLISHED,
            createdByUid = uid,
            createdByLabel = access.displayLabel,
            updatedByUid = uid,
            createdAt = Timestamp(Date(nowMs)),
            updatedAt = Timestamp(Date(nowMs)),
        )

        withContext(Dispatchers.IO) {
            dao.upsertAnnouncements(
                listOf(
                    CachedAnnouncementEntity(
                        cacheKey = annCacheKey(access.hospitalId, docId),
                        hospitalId = access.hospitalId,
                        announcementId = docId,
                        payloadJson = encodeAnnouncement(saved),
                        status = saved.effectiveStatus(),
                        updatedAtEpochMs = nowMs,
                    ),
                ),
            )
        }
        saved
    }

    override suspend fun changeAnnouncementStatus(
        access: NotificationCallerAccess,
        announcementId: String,
        newStatus: AnnouncementStatus,
    ): Result<Unit> = runCatching {
        require(access.canManageAnnouncements) { "You do not have permission to update announcements." }
        val uid = auth.currentUser?.uid.orEmpty().ifBlank { access.uid }
        val nowMs = System.currentTimeMillis()
        val updates = mutableMapOf<String, Any>(
            "status" to newStatus.name,
            "active" to (newStatus == AnnouncementStatus.PUBLISHED),
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (newStatus == AnnouncementStatus.PUBLISHED) {
            updates["publishAtEpochMs"] = nowMs
        }
        db.document(FirestorePaths.announcementDoc(access.hospitalId, announcementId))
            .update(updates)
            .await()
    }

    override suspend fun deleteAnnouncement(
        access: NotificationCallerAccess,
        announcement: HospitalAnnouncement,
    ): Result<Unit> = runCatching {
        val status = AnnouncementStatus.fromRaw(announcement.status, activeFallback = announcement.active)
        val allowed = if (status == AnnouncementStatus.PUBLISHED) {
            access.canDeletePublishedAnnouncements
        } else {
            access.canDeleteDraftOrArchived
        }
        require(allowed) { "You do not have permission to delete this announcement." }
        db.document(FirestorePaths.announcementDoc(access.hospitalId, announcement.id)).delete().await()
        withContext(Dispatchers.IO) {
            dao.deleteAnnouncement(annCacheKey(access.hospitalId, announcement.id))
        }
    }

    override suspend fun fetchReadReceipts(
        access: NotificationCallerAccess,
        announcementId: String,
    ): Result<List<AnnouncementReadReceipt>> = runCatching {
        require(access.canManageAnnouncements) { "Not permitted to view read status summary." }
        val docs = db.collection(FirestorePaths.announcementReads(access.hospitalId, announcementId))
            .limit(200L)
            .get()
            .await()
            .documents
        docs.mapNotNull { it.toObject(AnnouncementReadReceipt::class.java) }
            .sortedByDescending { it.readAtEpochMs }
    }

    override suspend fun loadCachedNotificationsForUser(
        hospitalId: String,
        userId: String,
    ): List<UnifiedNotificationItem> = withContext(Dispatchers.IO) {
        if (hospitalId.isBlank() || userId.isBlank()) return@withContext emptyList()
        dao.getNotificationsForUser(hospitalId, userId).map { entity ->
            UnifiedNotificationItem(
                id = entity.notificationId,
                sourceId = entity.notificationId.removePrefix("ann_"),
                title = entity.title,
                body = entity.body,
                category = NotificationCenterCategory.fromRaw(entity.category),
                priority = AnnouncementPriority.fromRaw(entity.priority),
                expiryDateIso = entity.expiryDateIso.takeIf { it.isNotBlank() },
                targetDepartmentName = entity.targetDepartmentName.takeIf { it.isNotBlank() },
                isAnnouncement = entity.isAnnouncement,
                read = entity.isRead,
                createdAtEpochMs = entity.createdAtEpochMs,
                pendingReadSync = entity.pendingReadSync,
            )
        }
    }

    override suspend fun syncEmployeeFeed(
        access: NotificationCallerAccess,
        todayIso: String,
    ): Result<List<UnifiedNotificationItem>> = runCatching {
        require(access.hospitalId.isNotBlank() && access.uid.isNotBlank()) { "User session is missing." }

        // First flush any offline read marks monotonically so local reads aren't lost
        runCatching { flushPendingReadSync(access) }

        val existingCachedById = withContext(Dispatchers.IO) {
            dao.getNotificationsForUser(access.hospitalId, access.uid).associateBy { it.notificationId }
        }

        val personalDocs = runCatching {
            db.collection(FirestorePaths.notifications(access.hospitalId))
                .whereEqualTo("userId", access.uid)
                .limit(NotificationConstants.NOTIFICATION_QUERY_LIMIT)
                .get()
                .await()
                .documents
        }.getOrDefault(emptyList())

        val personalItems = personalDocs.map { doc ->
            val id = doc.id
            val local = existingCachedById[id]
            val remoteRead = doc.getBoolean("read") == true
            val createdMs = doc.getTimestamp("createdAt")?.toDate()?.time ?: local?.createdAtEpochMs ?: 0L
            UnifiedNotificationItem(
                id = id,
                sourceId = id,
                title = doc.getString("title").orEmpty(),
                body = doc.getString("body").orEmpty(),
                category = NotificationCenterCategory.fromRaw(doc.getString("category")),
                priority = AnnouncementPriority.NORMAL,
                isAnnouncement = false,
                read = remoteRead || (local?.isRead == true), // monotonic conflict resolution
                createdAtEpochMs = createdMs,
                pendingReadSync = if (remoteRead) false else (local?.pendingReadSync == true),
            )
        }

        val annDocs = runCatching {
            var q: Query = db.collection(FirestorePaths.announcements(access.hospitalId))
            if (!access.canManageAnnouncements) {
                q = q.whereEqualTo("status", AnnouncementStatus.PUBLISHED.name)
            }
            q.limit(NotificationConstants.PAGE_SIZE)
                .get()
                .await()
                .documents
        }.getOrDefault(emptyList())

        val visibleAnnouncements = annDocs
            .mapNotNull { it.toObject(HospitalAnnouncement::class.java) }
            .filter { AnnouncementAudienceFilter.isVisibleToCaller(it, access, todayIso) }

        val annItems = visibleAnnouncements.map { a ->
            val stableId = "ann_${a.id}"
            val local = existingCachedById[stableId]
            val remoteReceiptRead = if (local?.isRead == true) {
                true
            } else {
                runCatching {
                    db.document(FirestorePaths.announcementReadDoc(access.hospitalId, a.id, access.uid))
                        .get()
                        .await()
                        .exists()
                }.getOrDefault(false)
            }
            val tsMs = a.publishAtEpochMs.takeIf { it > 0L }
                ?: a.createdAt?.toDate()?.time
                ?: local?.createdAtEpochMs
                ?: 0L
            UnifiedNotificationItem(
                id = stableId,
                sourceId = a.id,
                title = a.title,
                body = a.body,
                category = NotificationCenterCategory.fromRaw(a.category),
                priority = AnnouncementPriority.fromRaw(a.priority),
                audience = AnnouncementAudience.fromRaw(a.targetAudience),
                targetDepartmentName = a.targetDepartmentName,
                expiryDateIso = a.expiryDateIso,
                isAnnouncement = true,
                read = remoteReceiptRead || (local?.isRead == true),
                createdAtEpochMs = tsMs,
                pendingReadSync = if (remoteReceiptRead) false else (local?.pendingReadSync == true),
            )
        }

        val merged = NotificationDeduplicationHelper.deduplicateAndMerge(personalItems + annItems)
            .sortedByDescending { it.createdAtEpochMs }

        val nowMs = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            dao.upsertNotifications(
                merged.map { item ->
                    CachedNotificationEntity(
                        cacheKey = ntfCacheKey(access.hospitalId, access.uid, item.id),
                        hospitalId = access.hospitalId,
                        userId = access.uid,
                        notificationId = item.id,
                        title = item.title,
                        body = item.body,
                        category = item.category.key,
                        priority = item.priority.name,
                        isAnnouncement = item.isAnnouncement,
                        isRead = item.read,
                        pendingReadSync = item.pendingReadSync,
                        expiryDateIso = item.expiryDateIso.orEmpty(),
                        targetDepartmentName = item.targetDepartmentName.orEmpty(),
                        createdAtEpochMs = item.createdAtEpochMs,
                        updatedAtEpochMs = nowMs,
                    )
                },
            )
        }
        merged
    }

    override suspend fun markItemRead(
        access: NotificationCallerAccess,
        item: UnifiedNotificationItem,
        online: Boolean,
    ): Result<Unit> = runCatching {
        val nowMs = System.currentTimeMillis()
        val key = ntfCacheKey(access.hospitalId, access.uid, item.id)
        withContext(Dispatchers.IO) {
            dao.markRead(key, pendingSync = !online, nowMs = nowMs)
        }
        if (online) {
            val remoteOk = pushReadMarkRemote(access, item.id, item.isAnnouncement, item.sourceId)
            if (remoteOk) {
                withContext(Dispatchers.IO) {
                    dao.clearPendingReadSync(key, nowMs)
                }
            } else {
                withContext(Dispatchers.IO) {
                    dao.markRead(key, pendingSync = true, nowMs = nowMs)
                }
            }
        }
    }

    override suspend fun markAllRead(
        access: NotificationCallerAccess,
        items: List<UnifiedNotificationItem>,
        online: Boolean,
    ): Result<Unit> = runCatching {
        val nowMs = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            dao.markAllReadPendingSync(access.hospitalId, access.uid, nowMs)
        }
        if (online) {
            items.filter { !it.read || it.pendingReadSync }.forEach { item ->
                val ok = pushReadMarkRemote(access, item.id, item.isAnnouncement, item.sourceId)
                if (ok) {
                    withContext(Dispatchers.IO) {
                        dao.clearPendingReadSync(ntfCacheKey(access.hospitalId, access.uid, item.id), nowMs)
                    }
                }
            }
        }
    }

    override suspend fun flushPendingReadSync(access: NotificationCallerAccess): Int {
        val pending = withContext(Dispatchers.IO) {
            dao.getPendingReadSync(access.hospitalId, access.uid)
        }
        var synced = 0
        val nowMs = System.currentTimeMillis()
        for (entity in pending) {
            val sourceId = entity.notificationId.removePrefix("ann_")
            val ok = pushReadMarkRemote(access, entity.notificationId, entity.isAnnouncement, sourceId)
            if (ok) {
                withContext(Dispatchers.IO) {
                    dao.clearPendingReadSync(entity.cacheKey, nowMs)
                }
                synced++
            }
        }
        return synced
    }

    override suspend fun createIdempotentNotification(
        access: NotificationCallerAccess,
        recipientUid: String,
        eventKey: String,
        entityId: String,
        title: String,
        body: String,
        category: String,
    ): Result<String> = runCatching {
        require(access.canManageAnnouncements || access.isAdminOrHrRole) { "Not authorized to send notifications." }
        val docId = NotificationDeduplicationHelper.buildStableNotificationId(eventKey, entityId, recipientUid)
        val ref = db.document("${FirestorePaths.notifications(access.hospitalId)}/$docId")
        val existing = ref.get().await()
        if (!existing.exists()) {
            ref.set(
                mapOf(
                    "hospitalId" to access.hospitalId,
                    "userId" to recipientUid,
                    "title" to title.trim().take(120),
                    "body" to body.trim().take(500),
                    "category" to category,
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        docId
    }

    private suspend fun pushReadMarkRemote(
        access: NotificationCallerAccess,
        itemId: String,
        isAnnouncement: Boolean,
        sourceId: String,
    ): Boolean = runCatching {
        if (isAnnouncement) {
            db.document(FirestorePaths.announcementReadDoc(access.hospitalId, sourceId, access.uid))
                .set(
                    mapOf(
                        "hospitalId" to access.hospitalId,
                        "announcementId" to sourceId,
                        "employeeId" to access.employeeId.orEmpty(),
                        "readerLabel" to access.displayLabel.ifBlank { access.uid.take(8) },
                        "readAtEpochMs" to System.currentTimeMillis(),
                        "readAt" to FieldValue.serverTimestamp(),
                    ),
                )
                .await()
        } else {
            db.document("${FirestorePaths.notifications(access.hospitalId)}/$itemId")
                .update(mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
        }
        true
    }.getOrDefault(false)

    private fun mapToRulesNotificationCategory(category: NotificationCenterCategory): String = when (category) {
        NotificationCenterCategory.ATTENDANCE_UPDATES -> "ATTENDANCE"
        NotificationCenterCategory.CORRECTION_STATUS -> "ATTENDANCE_CORRECTION"
        NotificationCenterCategory.LEAVE_STATUS -> "LEAVE"
        NotificationCenterCategory.PAYROLL_SALARY_SLIP -> "SALARY_SLIP"
        NotificationCenterCategory.OVERTIME_STATUS -> "OVERTIME"
        NotificationCenterCategory.OUTDOOR_DUTY_STATUS -> "OUTDOOR_DUTY"
        NotificationCenterCategory.GENERAL_ANNOUNCEMENTS -> "ANNOUNCEMENT"
        NotificationCenterCategory.IMPORTANT_HR_NOTICE -> "HR_NOTICE"
        NotificationCenterCategory.PROFILE_UPDATE_STATUS -> "PROFILE_UPDATE"
        NotificationCenterCategory.LOAN_STATUS -> "LOAN"
        NotificationCenterCategory.RESIGNATION_EXIT -> "RESIGNATION"
        NotificationCenterCategory.ALL -> "ANNOUNCEMENT"
    }

    companion object {
        fun ntfCacheKey(hospitalId: String, userId: String, notificationId: String): String =
            "$hospitalId::$userId::$notificationId"

        fun annCacheKey(hospitalId: String, announcementId: String): String =
            "$hospitalId::$announcementId"

        fun encodeAnnouncement(a: HospitalAnnouncement): String = JSONObject().apply {
            put("id", a.id)
            put("hospitalId", a.hospitalId)
            put("title", a.title)
            put("body", a.body)
            put("category", a.category)
            put("priority", a.priority)
            put("targetAudience", a.targetAudience)
            put("targetDepartmentId", a.targetDepartmentId.orEmpty())
            put("targetDepartmentName", a.targetDepartmentName.orEmpty())
            put("targetEmployeeIds", JSONArray(a.targetEmployeeIds))
            put("targetUserIds", JSONArray(a.targetUserIds))
            put("publishAtEpochMs", a.publishAtEpochMs)
            put("expiryDateIso", a.expiryDateIso.orEmpty())
            put("status", a.status)
            put("active", a.active)
            put("createdByUid", a.createdByUid)
            put("createdByLabel", a.createdByLabel)
            put("updatedByUid", a.updatedByUid)
            put("readCount", a.readCount)
            put("createdAtMs", a.createdAt?.toDate()?.time ?: 0L)
        }.toString()

        fun decodeAnnouncement(raw: String): HospitalAnnouncement? = runCatching {
            val o = JSONObject(raw)
            val empArr = o.optJSONArray("targetEmployeeIds") ?: JSONArray()
            val uidArr = o.optJSONArray("targetUserIds") ?: JSONArray()
            val createdMs = o.optLong("createdAtMs", 0L)
            HospitalAnnouncement(
                id = o.optString("id"),
                hospitalId = o.optString("hospitalId"),
                title = o.optString("title"),
                body = o.optString("body"),
                category = o.optString("category", "HR_ANNOUNCEMENTS"),
                priority = o.optString("priority", "NORMAL"),
                targetAudience = o.optString("targetAudience", "ALL_EMPLOYEES"),
                targetDepartmentId = o.optString("targetDepartmentId").takeIf { it.isNotBlank() },
                targetDepartmentName = o.optString("targetDepartmentName").takeIf { it.isNotBlank() },
                targetEmployeeIds = (0 until empArr.length()).map { empArr.optString(it) }.filter { it.isNotBlank() },
                targetUserIds = (0 until uidArr.length()).map { uidArr.optString(it) }.filter { it.isNotBlank() },
                publishAtEpochMs = o.optLong("publishAtEpochMs", 0L),
                expiryDateIso = o.optString("expiryDateIso").takeIf { it.isNotBlank() },
                status = o.optString("status", "PUBLISHED"),
                active = o.optBoolean("active", true),
                createdByUid = o.optString("createdByUid"),
                createdByLabel = o.optString("createdByLabel"),
                updatedByUid = o.optString("updatedByUid"),
                readCount = o.optInt("readCount", 0),
                createdAt = if (createdMs > 0L) Timestamp(Date(createdMs)) else null,
            )
        }.getOrNull()
    }
}
