package com.example.repositories

import com.example.data.local.EssCacheDao
import com.example.data.local.EssCacheEntity
import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.models.AppNotification
import com.example.models.Employee
import com.example.models.EssAuditAction
import com.example.models.EssAuditEntry
import com.example.models.EssConstants
import com.example.models.EssDashboardConfig
import com.example.models.EssDashboardSnapshot
import com.example.models.EssEditableField
import com.example.models.HospitalAnnouncement
import com.example.models.HrPermissions
import com.example.models.ProfileUpdateRequest
import com.example.models.SupportRequest
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

data class EssCallerAccess(
    val uid: String,
    val role: UserRole,
    val hospitalId: String,
    val hrPermissions: HrPermissions = HrPermissions(),
    val hrAccountActive: Boolean = false,
) {
    val isAdmin: Boolean get() = role == UserRole.HOSPITAL_ADMIN
    val canConfigureDashboard: Boolean get() = isAdmin || (hrAccountActive && hrPermissions.employeeDashboardConfig)
    val canManageProfileRequests: Boolean get() = isAdmin || (hrAccountActive && hrPermissions.employeeProfileRequestMgmt)
    val canManageSupport: Boolean get() = isAdmin || (hrAccountActive && hrPermissions.employeeSupportMgmt)
    val canManageAnnouncements: Boolean get() = isAdmin || (hrAccountActive && (hrPermissions.employeeAnnouncementMgmt || hrPermissions.announcementsMgmt))
}

interface EssRepository {
    fun observeConfig(hospitalId: String): Flow<EssDashboardConfig>
    fun observeMyProfileUpdateRequests(hospitalId: String, userId: String): Flow<List<ProfileUpdateRequest>>
    fun observeAllProfileUpdateRequests(hospitalId: String): Flow<List<ProfileUpdateRequest>>
    fun observeMySupportRequests(hospitalId: String, userId: String): Flow<List<SupportRequest>>
    fun observeAllSupportRequests(hospitalId: String): Flow<List<SupportRequest>>
    fun observeMyNotifications(hospitalId: String, userId: String): Flow<List<AppNotification>>
    fun observeAnnouncements(hospitalId: String, publishedOnly: Boolean = false): Flow<List<HospitalAnnouncement>>
    fun observeEssAudit(hospitalId: String): Flow<List<EssAuditEntry>>

    suspend fun saveConfig(access: EssCallerAccess, config: EssDashboardConfig): Result<Unit>
    suspend fun checkMobileOrEmailConflict(
        hospitalId: String,
        employeeId: String,
        mobileNormalized: String?,
        emailLower: String?,
    ): Pair<Boolean, Boolean>

    suspend fun submitProfileUpdateRequest(
        access: EssCallerAccess,
        employee: Employee,
        fieldChanges: Map<String, String>,
        previousValues: Map<String, String>,
        normalizedMobile: String?,
        normalizedEmail: String?,
        reason: String,
        clientOpId: String = IdGenerator.newOperationId("pur"),
    ): Result<String>

    suspend fun cancelProfileUpdateRequest(access: EssCallerAccess, requestId: String): Result<Unit>

    suspend fun reviewProfileUpdateRequest(
        access: EssCallerAccess,
        requestId: String,
        approve: Boolean,
        remarks: String,
    ): Result<Unit>

    suspend fun submitSupportRequest(
        access: EssCallerAccess,
        employee: Employee,
        category: String,
        subject: String,
        description: String,
        priority: String,
        clientOpId: String = IdGenerator.newOperationId("sup"),
    ): Result<String>

    suspend fun updateSupportRequest(
        access: EssCallerAccess,
        requestId: String,
        status: String,
        assignedDepartment: String,
        responseRemarks: String,
    ): Result<Unit>

    suspend fun markNotificationRead(access: EssCallerAccess, notificationId: String): Result<Unit>
    suspend fun markAllNotificationsRead(access: EssCallerAccess, notificationIds: List<String>): Result<Unit>

    suspend fun createAnnouncement(
        access: EssCallerAccess,
        title: String,
        body: String,
        priority: String,
    ): Result<String>

    suspend fun toggleAnnouncementActive(
        access: EssCallerAccess,
        announcementId: String,
        active: Boolean,
    ): Result<Unit>

    suspend fun loadCachedSnapshot(hospitalId: String, userId: String): EssDashboardSnapshot?
    suspend fun saveCachedSnapshot(snapshot: EssDashboardSnapshot)
    suspend fun getReadAnnouncementIds(hospitalId: String, userId: String): Set<String>
    suspend fun markAnnouncementReadLocally(hospitalId: String, userId: String, announcementId: String)
}

class FirebaseEssRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val essCacheDao: EssCacheDao,
) : EssRepository {

    private fun cacheKey(hospitalId: String, userId: String): String = "$hospitalId:$userId"

    override fun observeConfig(hospitalId: String): Flow<EssDashboardConfig> =
        db.document(FirestorePaths.essConfigDoc(hospitalId))
            .snapshots()
            .map { snap -> snap.toObject(EssDashboardConfig::class.java) ?: EssDashboardConfig(hospitalId = hospitalId) }
            .catch { emit(EssDashboardConfig(hospitalId = hospitalId)) }

    override fun observeMyProfileUpdateRequests(hospitalId: String, userId: String): Flow<List<ProfileUpdateRequest>> =
        db.collection(FirestorePaths.profileUpdateRequests(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .snapshots()
            .map { qs -> qs.toObjects(ProfileUpdateRequest::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }

    override fun observeAllProfileUpdateRequests(hospitalId: String): Flow<List<ProfileUpdateRequest>> =
        db.collection(FirestorePaths.profileUpdateRequests(hospitalId))
            .snapshots()
            .map { qs -> qs.toObjects(ProfileUpdateRequest::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }

    override fun observeMySupportRequests(hospitalId: String, userId: String): Flow<List<SupportRequest>> =
        db.collection(FirestorePaths.supportRequests(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .snapshots()
            .map { qs -> qs.toObjects(SupportRequest::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }

    override fun observeAllSupportRequests(hospitalId: String): Flow<List<SupportRequest>> =
        db.collection(FirestorePaths.supportRequests(hospitalId))
            .snapshots()
            .map { qs -> qs.toObjects(SupportRequest::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }

    override fun observeMyNotifications(hospitalId: String, userId: String): Flow<List<AppNotification>> =
        db.collection(FirestorePaths.notifications(hospitalId))
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { qs -> qs.toObjects(AppNotification::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }

    override fun observeAnnouncements(hospitalId: String, publishedOnly: Boolean): Flow<List<HospitalAnnouncement>> {
        val base = db.collection(FirestorePaths.announcements(hospitalId))
        val query = if (publishedOnly) base.whereEqualTo("status", "PUBLISHED") else base
        return query
            .snapshots()
            .map { qs -> qs.toObjects(HospitalAnnouncement::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }
    }

    override fun observeEssAudit(hospitalId: String): Flow<List<EssAuditEntry>> =
        db.collection(FirestorePaths.essAudit(hospitalId))
            .snapshots()
            .map { qs -> qs.toObjects(EssAuditEntry::class.java).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } }
            .catch { emit(emptyList()) }

    override suspend fun saveConfig(access: EssCallerAccess, config: EssDashboardConfig): Result<Unit> = runCatching {
        if (!access.canConfigureDashboard) error("Not permitted to configure employee dashboard.")
        val uid = auth.currentUser?.uid ?: access.uid
        val ref = db.document(FirestorePaths.essConfigDoc(access.hospitalId))
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to access.hospitalId,
            "visibleCards" to config.visibleCards,
            "cardOrder" to config.cardOrder,
            "disabledModules" to config.disabledModules,
            "announcementsVisible" to config.announcementsVisible,
            "editableProfileFields" to config.editableProfileFields,
            "requireProfileApproval" to config.requireProfileApproval,
            "hrContactName" to config.hrContactName.trim(),
            "supportEmail" to config.supportEmail.trim(),
            "supportPhone" to config.supportPhone.trim(),
            "supportHours" to config.supportHours.trim(),
            "faqs" to config.faqs.map { mapOf("id" to it.id, "question" to it.question, "answer" to it.answer, "category" to it.category) },
            "helpArticles" to config.helpArticles.map {
                mapOf("id" to it.id, "title" to it.title, "summary" to it.summary, "content" to it.content, "category" to it.category)
            },
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val snap = ref.get().await()
        if (!snap.exists()) payload["createdAt"] = FieldValue.serverTimestamp()
        ref.set(payload).await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_DASHBOARD_CONFIG_UPDATED.name,
            entityType = "ESS_CONFIG",
            entityId = "default",
            summary = "Updated ESS config (${config.visibleCards.size} cards, ${config.disabledModules.size} disabled modules)",
        )
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.essConfigDoc(access.hospitalId)) }

    override suspend fun checkMobileOrEmailConflict(
        hospitalId: String,
        employeeId: String,
        mobileNormalized: String?,
        emailLower: String?,
    ): Pair<Boolean, Boolean> {
        var dupMobile = false
        var dupEmail = false
        if (!mobileNormalized.isNullOrBlank()) {
            val q = db.collection(FirestorePaths.employees(hospitalId))
                .whereEqualTo("mobileNormalized", mobileNormalized)
                .get().await()
            dupMobile = q.documents.any { it.id != employeeId }
        }
        if (!emailLower.isNullOrBlank()) {
            val q = db.collection(FirestorePaths.employees(hospitalId))
                .whereEqualTo("emailLower", emailLower)
                .get().await()
            dupEmail = q.documents.any { it.id != employeeId }
        }
        return dupMobile to dupEmail
    }

    override suspend fun submitProfileUpdateRequest(
        access: EssCallerAccess,
        employee: Employee,
        fieldChanges: Map<String, String>,
        previousValues: Map<String, String>,
        normalizedMobile: String?,
        normalizedEmail: String?,
        reason: String,
        clientOpId: String,
    ): Result<String> = runCatching {
        val uid = auth.currentUser?.uid ?: access.uid
        require(employee.userId == uid) { "Cannot request profile change for another employee." }
        val docId = "pur_${clientOpId.take(20)}"
        val ref = db.document(FirestorePaths.profileUpdateRequestDoc(access.hospitalId, docId))
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to access.hospitalId,
            "employeeId" to employee.id,
            "employeeUserId" to uid,
            "employeeCode" to employee.employeeCode,
            "employeeName" to employee.fullName,
            "fieldChanges" to fieldChanges,
            "previousValues" to previousValues,
            "requestedMobileNormalized" to normalizedMobile,
            "requestedEmailLower" to normalizedEmail,
            "reason" to reason.trim(),
            "status" to "PENDING",
            "reviewRemarks" to "",
            "reviewedByUid" to null,
            "reviewedAt" to null,
            "clientOperationId" to clientOpId,
            "backendValidationStatus" to EssConstants.PENDING_BACKEND_VALIDATION,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(payload).await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_PROFILE_UPDATE_REQUESTED.name,
            entityType = "PROFILE_UPDATE_REQUEST",
            entityId = docId,
            summary = "Requested update to fields: ${fieldChanges.keys.joinToString()}",
            clientOpId = clientOpId,
        )
        docId
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.profileUpdateRequests(access.hospitalId)) }

    override suspend fun cancelProfileUpdateRequest(access: EssCallerAccess, requestId: String): Result<Unit> = runCatching {
        val uid = auth.currentUser?.uid ?: access.uid
        val ref = db.document(FirestorePaths.profileUpdateRequestDoc(access.hospitalId, requestId))
        ref.update(mapOf("status" to "CANCELLED", "updatedAt" to FieldValue.serverTimestamp())).await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_PROFILE_UPDATE_CANCELLED.name,
            entityType = "PROFILE_UPDATE_REQUEST",
            entityId = requestId,
            summary = "Employee cancelled pending profile update request",
        )
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.profileUpdateRequestDoc(access.hospitalId, requestId)) }

    override suspend fun reviewProfileUpdateRequest(
        access: EssCallerAccess,
        requestId: String,
        approve: Boolean,
        remarks: String,
    ): Result<Unit> = runCatching {
        if (!access.canManageProfileRequests) error("Not permitted to review profile update requests.")
        val uid = auth.currentUser?.uid ?: access.uid
        if (!approve && remarks.trim().length < 3) error("Rejection remarks are required (min 3 characters).")
        val reqRef = db.document(FirestorePaths.profileUpdateRequestDoc(access.hospitalId, requestId))
        db.runTransaction { tx ->
            val snap = tx.get(reqRef)
            val req = snap.toObject(ProfileUpdateRequest::class.java) ?: error("Profile request not found.")
            if (req.status != "PENDING") error("Only pending requests can be reviewed.")
            if (req.employeeUserId == uid) error("Self-approval is not allowed.")
            val newStatus = if (approve) "APPROVED" else "REJECTED"
            tx.update(
                reqRef,
                mapOf(
                    "status" to newStatus,
                    "reviewRemarks" to remarks.trim(),
                    "reviewedByUid" to uid,
                    "reviewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (approve && req.employeeId.isNotBlank()) {
                val empRef = db.document(FirestorePaths.employeeDoc(access.hospitalId, req.employeeId))
                val empUpdates = hashMapOf<String, Any?>(
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                req.fieldChanges[EssEditableField.MOBILE.name]?.let {
                    empUpdates["phone"] = it
                    req.requestedMobileNormalized?.let { norm -> empUpdates["mobileNormalized"] = norm }
                }
                req.fieldChanges[EssEditableField.EMAIL.name]?.let {
                    empUpdates["email"] = it
                    empUpdates["emailLower"] = it.lowercase()
                }
                req.fieldChanges[EssEditableField.ADDRESS.name]?.let {
                    empUpdates["address"] = it
                }
                req.fieldChanges[EssEditableField.PROFILE_PHOTO_META.name]?.let {
                    empUpdates["profilePhotoUploadStatus"] = EssConstants.PENDING_STORAGE
                }
                tx.update(empRef, empUpdates)
            }
        }.await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = if (approve) EssAuditAction.EMPLOYEE_PROFILE_UPDATE_APPROVED.name else EssAuditAction.EMPLOYEE_PROFILE_UPDATE_REJECTED.name,
            entityType = "PROFILE_UPDATE_REQUEST",
            entityId = requestId,
            summary = if (approve) "Approved profile update request" else "Rejected profile update request",
        )
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.profileUpdateRequestDoc(access.hospitalId, requestId)) }

    override suspend fun submitSupportRequest(
        access: EssCallerAccess,
        employee: Employee,
        category: String,
        subject: String,
        description: String,
        priority: String,
        clientOpId: String,
    ): Result<String> = runCatching {
        val uid = auth.currentUser?.uid ?: access.uid
        require(subject.trim().length in 3..120) { "Subject must be 3–120 characters." }
        require(description.trim().length in 5..1000) { "Description must be 5–1000 characters." }
        val docId = "sup_${clientOpId.take(20)}"
        val ref = db.document(FirestorePaths.supportRequestDoc(access.hospitalId, docId))
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to access.hospitalId,
            "employeeId" to employee.id,
            "employeeUserId" to uid,
            "employeeCode" to employee.employeeCode,
            "employeeName" to employee.fullName,
            "category" to category,
            "subject" to subject.trim(),
            "description" to description.trim(),
            "priority" to priority,
            "status" to "OPEN",
            "assignedDepartment" to "",
            "responseRemarks" to "",
            "updatedByUid" to null,
            "clientOperationId" to clientOpId,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(payload).await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_SUPPORT_REQUEST_CREATED.name,
            entityType = "SUPPORT_REQUEST",
            entityId = docId,
            summary = "Support request submitted ($category / $priority)",
            clientOpId = clientOpId,
        )
        docId
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.supportRequests(access.hospitalId)) }

    override suspend fun updateSupportRequest(
        access: EssCallerAccess,
        requestId: String,
        status: String,
        assignedDepartment: String,
        responseRemarks: String,
    ): Result<Unit> = runCatching {
        if (!access.canManageSupport) error("Not permitted to manage support requests.")
        val uid = auth.currentUser?.uid ?: access.uid
        val ref = db.document(FirestorePaths.supportRequestDoc(access.hospitalId, requestId))
        ref.update(
            mapOf(
                "status" to status,
                "assignedDepartment" to assignedDepartment.trim(),
                "responseRemarks" to responseRemarks.trim(),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_SUPPORT_REQUEST_UPDATED.name,
            entityType = "SUPPORT_REQUEST",
            entityId = requestId,
            summary = "Support request status updated to $status",
        )
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.supportRequestDoc(access.hospitalId, requestId)) }

    override suspend fun markNotificationRead(access: EssCallerAccess, notificationId: String): Result<Unit> = runCatching {
        val uid = auth.currentUser?.uid ?: access.uid
        db.document("${FirestorePaths.notifications(access.hospitalId)}/$notificationId")
            .update(mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_NOTIFICATION_READ.name,
            entityType = "NOTIFICATION",
            entityId = notificationId,
            summary = "Notification marked as read",
        )
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.notifications(access.hospitalId)) }

    override suspend fun markAllNotificationsRead(access: EssCallerAccess, notificationIds: List<String>): Result<Unit> = runCatching {
        if (notificationIds.isEmpty()) return@runCatching
        val batch = db.batch()
        notificationIds.take(400).forEach { id ->
            val ref = db.document("${FirestorePaths.notifications(access.hospitalId)}/$id")
            batch.update(ref, mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
        }
        batch.commit().await()
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.notifications(access.hospitalId)) }

    override suspend fun createAnnouncement(
        access: EssCallerAccess,
        title: String,
        body: String,
        priority: String,
    ): Result<String> = runCatching {
        if (!access.canManageAnnouncements) error("Not permitted to manage announcements.")
        val uid = auth.currentUser?.uid ?: access.uid
        val docId = "ann_${IdGenerator.newOperationId("ann").take(16)}"
        val ref = db.document(FirestorePaths.announcementDoc(access.hospitalId, docId))
        ref.set(
            mapOf(
                "hospitalId" to access.hospitalId,
                "title" to title.trim(),
                "body" to body.trim(),
                "category" to "HR_ANNOUNCEMENTS",
                "priority" to priority,
                "active" to true,
                "createdByUid" to uid,
                "updatedByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        writeAudit(
            hospitalId = access.hospitalId,
            actorUid = uid,
            action = EssAuditAction.EMPLOYEE_ANNOUNCEMENT_CREATED.name,
            entityType = "ANNOUNCEMENT",
            entityId = docId,
            summary = "Announcement published: ${title.trim().take(60)}",
        )
        docId
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.announcements(access.hospitalId)) }

    override suspend fun toggleAnnouncementActive(
        access: EssCallerAccess,
        announcementId: String,
        active: Boolean,
    ): Result<Unit> = runCatching {
        if (!access.canManageAnnouncements) error("Not permitted to manage announcements.")
        val uid = auth.currentUser?.uid ?: access.uid
        db.document(FirestorePaths.announcementDoc(access.hospitalId, announcementId))
            .update(mapOf("active" to active, "updatedByUid" to uid, "updatedAt" to FieldValue.serverTimestamp()))
            .await()
        Unit
    }.onFailure { if (it is CancellationException) throw it; handleFirestoreError(it, OperationType.WRITE, FirestorePaths.announcementDoc(access.hospitalId, announcementId)) }

    override suspend fun loadCachedSnapshot(hospitalId: String, userId: String): EssDashboardSnapshot? = try {
        val row = essCacheDao.getCache(cacheKey(hospitalId, userId)) ?: return null
        if (row.snapshotJson.isBlank() || row.snapshotJson == "{}") return null
        decodeSnapshot(row.snapshotJson).copy(lastSyncedEpochMs = row.lastSyncedEpochMs, isFromCache = true)
    } catch (_: Exception) {
        null
    }

    override suspend fun saveCachedSnapshot(snapshot: EssDashboardSnapshot) {
        try {
            val key = cacheKey(snapshot.hospitalId, snapshot.userId)
            val existing = essCacheDao.getCache(key)
            val entity = EssCacheEntity(
                cacheKey = key,
                hospitalId = snapshot.hospitalId,
                userId = snapshot.userId,
                employeeId = snapshot.employeeId,
                snapshotJson = encodeSnapshot(snapshot.copy(isFromCache = false)),
                readAnnouncementIdsCsv = existing?.readAnnouncementIdsCsv.orEmpty(),
                lastSyncedEpochMs = snapshot.lastSyncedEpochMs,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            essCacheDao.upsertCache(entity)
        } catch (_: Exception) {
            // Non-fatal offline cache failure
        }
    }

    private fun encodeSnapshot(s: EssDashboardSnapshot): String = JSONObject().apply {
        put("hospitalId", s.hospitalId)
        put("userId", s.userId)
        put("employeeId", s.employeeId)
        put("employeeCode", s.employeeCode)
        put("fullName", s.fullName)
        put("departmentName", s.departmentName)
        put("designationName", s.designationName)
        put("employmentStatus", s.employmentStatus)
        put("photoStatus", s.photoStatus)
        put("todayDateIso", s.todayDateIso)
        put("greetingKey", s.greetingKey)
        put("todayAttendanceText", s.todayAttendanceText)
        put("todayAttendanceSub", s.todayAttendanceSub)
        put("monthlyAttendanceText", s.monthlyAttendanceText)
        put("monthlyAttendanceSub", s.monthlyAttendanceSub)
        put("leaveBalanceText", s.leaveBalanceText)
        put("leaveBalanceSub", s.leaveBalanceSub)
        put("currentShiftText", s.currentShiftText)
        put("currentShiftSub", s.currentShiftSub)
        put("pendingLeaveText", s.pendingLeaveText)
        put("pendingLeaveSub", s.pendingLeaveSub)
        put("upcomingHolidaysText", s.upcomingHolidaysText)
        put("upcomingHolidaysSub", s.upcomingHolidaysSub)
        put("latestSalarySlipText", s.latestSalarySlipText)
        put("latestSalarySlipSub", s.latestSalarySlipSub)
        put("loanOutstandingText", s.loanOutstandingText)
        put("loanOutstandingSub", s.loanOutstandingSub)
        put("pendingTasksText", s.pendingTasksText)
        put("pendingTasksSub", s.pendingTasksSub)
        put("notificationsText", s.notificationsText)
        put("notificationsSub", s.notificationsSub)
        put("pendingTasksCount", s.pendingTasksCount)
        put("unreadNotificationsCount", s.unreadNotificationsCount)
        put("lastSyncedEpochMs", s.lastSyncedEpochMs)
    }.toString()

    private fun decodeSnapshot(raw: String): EssDashboardSnapshot {
        val o = JSONObject(raw)
        val na = EssConstants.NOT_AVAILABLE
        return EssDashboardSnapshot(
            hospitalId = o.optString("hospitalId", ""),
            userId = o.optString("userId", ""),
            employeeId = o.optString("employeeId", ""),
            employeeCode = o.optString("employeeCode", ""),
            fullName = o.optString("fullName", ""),
            departmentName = o.optString("departmentName", ""),
            designationName = o.optString("designationName", ""),
            employmentStatus = o.optString("employmentStatus", ""),
            photoStatus = o.optString("photoStatus", ""),
            todayDateIso = o.optString("todayDateIso", ""),
            greetingKey = o.optString("greetingKey", "morning"),
            todayAttendanceText = o.optString("todayAttendanceText", na),
            todayAttendanceSub = o.optString("todayAttendanceSub", ""),
            monthlyAttendanceText = o.optString("monthlyAttendanceText", na),
            monthlyAttendanceSub = o.optString("monthlyAttendanceSub", ""),
            leaveBalanceText = o.optString("leaveBalanceText", na),
            leaveBalanceSub = o.optString("leaveBalanceSub", ""),
            currentShiftText = o.optString("currentShiftText", na),
            currentShiftSub = o.optString("currentShiftSub", ""),
            pendingLeaveText = o.optString("pendingLeaveText", na),
            pendingLeaveSub = o.optString("pendingLeaveSub", ""),
            upcomingHolidaysText = o.optString("upcomingHolidaysText", na),
            upcomingHolidaysSub = o.optString("upcomingHolidaysSub", ""),
            latestSalarySlipText = o.optString("latestSalarySlipText", na),
            latestSalarySlipSub = o.optString("latestSalarySlipSub", ""),
            loanOutstandingText = o.optString("loanOutstandingText", na),
            loanOutstandingSub = o.optString("loanOutstandingSub", ""),
            pendingTasksText = o.optString("pendingTasksText", na),
            pendingTasksSub = o.optString("pendingTasksSub", ""),
            notificationsText = o.optString("notificationsText", na),
            notificationsSub = o.optString("notificationsSub", ""),
            pendingTasksCount = o.optInt("pendingTasksCount", 0),
            unreadNotificationsCount = o.optInt("unreadNotificationsCount", 0),
            lastSyncedEpochMs = o.optLong("lastSyncedEpochMs", 0L),
            isFromCache = true,
        )
    }

    override suspend fun getReadAnnouncementIds(hospitalId: String, userId: String): Set<String> = try {
        essCacheDao.getCache(cacheKey(hospitalId, userId))
            ?.readAnnouncementIdsCsv
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()
    } catch (_: Exception) {
        emptySet()
    }

    override suspend fun markAnnouncementReadLocally(hospitalId: String, userId: String, announcementId: String) {
        try {
            val key = cacheKey(hospitalId, userId)
            val existing = essCacheDao.getCache(key)
            val current = existing?.readAnnouncementIdsCsv
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toMutableSet()
                ?: mutableSetOf()
            current.add(announcementId)
            essCacheDao.upsertCache(
                (existing ?: EssCacheEntity(
                    cacheKey = key,
                    hospitalId = hospitalId,
                    userId = userId,
                    employeeId = "",
                    snapshotJson = "{}",
                )).copy(
                    readAnnouncementIdsCsv = current.joinToString(","),
                    updatedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        } catch (_: Exception) {
            // Non-fatal local read marker
        }
    }

    private suspend fun writeAudit(
        hospitalId: String,
        actorUid: String,
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
        clientOpId: String = IdGenerator.newOperationId("ea"),
    ) {
        val auditId = "ea_${IdGenerator.newOperationId("a").take(18)}"
        db.document(FirestorePaths.essAuditDoc(hospitalId, auditId))
            .set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "actorUid" to actorUid,
                    "action" to action,
                    "entityType" to entityType,
                    "entityId" to entityId,
                    "summary" to summary.take(240),
                    "clientOperationId" to clientOpId,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
    }
}
