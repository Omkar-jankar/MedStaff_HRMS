package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.OrgManagementPolicy
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.DepartmentEmployeeCount
import com.example.models.DepartmentFormInput
import com.example.models.Designation
import com.example.models.DesignationFormInput
import com.example.models.Employee
import com.example.models.HrAccountStatus
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.OrgDashboardMetrics
import com.example.models.OrgStatus
import com.example.models.UserRole
import com.example.utils.IdGenerator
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

interface OrganizationRepository {
    fun observeDepartments(hospitalId: String, limitCount: Long = 50): Flow<List<Department>>
    fun observeDepartment(hospitalId: String, departmentId: String): Flow<Department?>
    fun observeDesignations(hospitalId: String, limitCount: Long = 100): Flow<List<Designation>>
    fun observeDesignation(hospitalId: String, designationId: String): Flow<Designation?>
    fun observeOrgActivityLogs(hospitalId: String, entityId: String? = null, limitCount: Long = 40): Flow<List<AuditLog>>
    suspend fun fetchOrgDashboardMetrics(hospitalId: String): Result<OrgDashboardMetrics>
    suspend fun fetchCurrentCallerOrgPermissions(hospitalId: String): Result<HrPermissions>

    suspend fun createDepartment(
        input: DepartmentFormInput,
        actorLabel: String,
    ): Result<Department>

    suspend fun updateDepartment(
        hospitalId: String,
        departmentId: String,
        input: DepartmentFormInput,
        actorLabel: String,
    ): Result<Unit>

    suspend fun setDepartmentActive(
        hospitalId: String,
        departmentId: String,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun createDesignation(
        input: DesignationFormInput,
        actorLabel: String,
    ): Result<Designation>

    suspend fun updateDesignation(
        hospitalId: String,
        designationId: String,
        input: DesignationFormInput,
        actorLabel: String,
    ): Result<Unit>

    suspend fun setDesignationActive(
        hospitalId: String,
        designationId: String,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit>
}

/**
 * Multi-tenant Phase 7 repository for hospital Departments & Designations.
 *
 * Security & Spark-plan notes:
 * - All uniqueness reservations use tenant-scoped Firestore transactions under
 *   `/hospitals/{hospitalId}/{deptNameIndex|deptCodeIndex|desigNameIndex|desigCodeIndex}`
 *   with immutable create-only rules (no client-side delete).
 *   While `AUTH_BACKEND_BASE_URL` is NOT_CONFIGURED, uniqueness enforcement runs via
 *   Firestore transactions + Security Rules rather than a trusted server endpoint.
 * - Deletion of departments or designations is intentionally omitted to protect
 *   historical employee references; deactivation preserves all existing links.
 * - HR users must hold active `departmentMgmt` / `designationMgmt` permissions.
 */
class FirebaseOrganizationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : OrganizationRepository {

    private data class CallerContext(
        val uid: String,
        val role: UserRole,
        val hospitalId: String?,
        val hrActive: Boolean,
        val hrPermissions: HrPermissions,
    )

    private suspend fun fetchCallerContext(targetHospitalId: String): CallerContext {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("Authenticated session required.")
        val userDoc = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
        if (!userDoc.exists() || userDoc.getBoolean("active") != true) {
            throw SecurityException("Active user account required.")
        }
        val role = UserRole.fromRaw(userDoc.getString("role"))
        val hospitalId = userDoc.getString("hospitalId")?.trim()?.takeIf { it.isNotEmpty() }
        if (role == UserRole.HR_MANAGER && hospitalId == targetHospitalId) {
            val hrSnap = db.collection(FirestorePaths.hrAccounts(targetHospitalId))
                .whereEqualTo("authUid", uid)
                .limit(1)
                .get(Source.SERVER)
                .await()
            val hrDoc = hrSnap.documents.firstOrNull()
            val hrActive = hrDoc != null &&
                hrDoc.getBoolean("active") == true &&
                HrAccountStatus.fromRaw(hrDoc.getString("status")) == HrAccountStatus.ACTIVE
            @Suppress("UNCHECKED_CAST")
            val perms = HrPermissions.fromMap(hrDoc?.get("permissions") as? Map<String, Boolean>)
            return CallerContext(uid, role, hospitalId, hrActive, perms)
        }
        val adminPerms = if (role == UserRole.HOSPITAL_ADMIN && hospitalId == targetHospitalId) {
            HrPermissions(departmentMgmt = true, designationMgmt = true)
        } else {
            HrPermissions()
        }
        return CallerContext(uid, role, hospitalId, role == UserRole.HOSPITAL_ADMIN, adminPerms)
    }

    private suspend fun requireDepartmentManager(targetHospitalId: String): CallerContext {
        val ctx = fetchCallerContext(targetHospitalId)
        if (!OrgManagementPolicy.canManageDepartments(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to manage departments for this hospital.")
        }
        return ctx
    }

    private suspend fun requireDesignationManager(targetHospitalId: String): CallerContext {
        val ctx = fetchCallerContext(targetHospitalId)
        if (!OrgManagementPolicy.canManageDesignations(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to manage designations for this hospital.")
        }
        return ctx
    }

    private suspend fun recordOrgAudit(
        hospitalId: String,
        actorUid: String,
        actorRole: UserRole,
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val data = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to action.take(80),
            "entityType" to entityType.take(40),
            "entityId" to entityId.take(128),
            "summary" to "[$actorRole] $summary".take(300),
            "clientOperationId" to IdGenerator.newOperationId("org_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(data).await()
        }
    }

    override suspend fun fetchCurrentCallerOrgPermissions(hospitalId: String): Result<HrPermissions> = try {
        val ctx = fetchCallerContext(hospitalId)
        Result.success(ctx.hrPermissions)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    override fun observeDepartments(hospitalId: String, limitCount: Long): Flow<List<Department>> =
        db.collection(FirestorePaths.departments(hospitalId))
            .orderBy("name", Query.Direction.ASCENDING)
            .limit(limitCount.coerceIn(1L, 300L))
            .snapshots()
            .map { snap ->
                snap.toObjects(Department::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.departments(hospitalId))
                }
                throw error
            }

    override fun observeDepartment(hospitalId: String, departmentId: String): Flow<Department?> =
        db.document(FirestorePaths.departmentDoc(hospitalId, departmentId))
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(Department::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.departmentDoc(hospitalId, departmentId))
                }
                throw error
            }

    override fun observeDesignations(hospitalId: String, limitCount: Long): Flow<List<Designation>> =
        db.collection(FirestorePaths.designations(hospitalId))
            .orderBy("title", Query.Direction.ASCENDING)
            .limit(limitCount.coerceIn(1L, 500L))
            .snapshots()
            .map { snap ->
                snap.toObjects(Designation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.designations(hospitalId))
                }
                throw error
            }

    override fun observeDesignation(hospitalId: String, designationId: String): Flow<Designation?> =
        db.document(FirestorePaths.designationDoc(hospitalId, designationId))
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(Designation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.designationDoc(hospitalId, designationId))
                }
                throw error
            }

    override fun observeOrgActivityLogs(
        hospitalId: String,
        entityId: String?,
        limitCount: Long,
    ): Flow<List<AuditLog>> =
        db.collection(FirestorePaths.auditLogs(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount.coerceIn(1L, 120L))
            .snapshots()
            .map { snap ->
                snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { log ->
                        (log.entityType == "DEPARTMENT" || log.entityType == "DESIGNATION") &&
                            (entityId.isNullOrBlank() || log.entityId == entityId)
                    }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.auditLogs(hospitalId))
                }
                throw error
            }

    override suspend fun fetchOrgDashboardMetrics(hospitalId: String): Result<OrgDashboardMetrics> = try {
        val ctx = fetchCallerContext(hospitalId)
        val allowed = (ctx.role == UserRole.HOSPITAL_ADMIN && ctx.hospitalId == hospitalId) ||
            (ctx.role == UserRole.HR_MANAGER && ctx.hospitalId == hospitalId && ctx.hrActive &&
                (ctx.hrPermissions.hasPermission(HrPermissionKey.DEPARTMENT_MANAGEMENT) ||
                    ctx.hrPermissions.hasPermission(HrPermissionKey.DESIGNATION_MANAGEMENT)))
        if (!allowed) {
            throw SecurityException("Not authorized to view organization metrics for this hospital.")
        }

        val deptSnap = db.collection(FirestorePaths.departments(hospitalId)).get().await()
        val depts = deptSnap.toObjects(Department::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        val desigSnap = db.collection(FirestorePaths.designations(hospitalId)).get().await()
        val desigs = desigSnap.toObjects(Designation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        val empSnap = runCatching { db.collection(FirestorePaths.employees(hospitalId)).get().await() }.getOrNull()
        val emps = empSnap?.toObjects(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).orEmpty()

        val desigsByDept = desigs.groupBy { it.departmentId }
        val empsByDept = emps.groupBy { it.departmentId }
        val empsByDesig = emps.groupingBy { it.designationId }.eachCount()

        val deptCounts = depts
            .sortedBy { it.name.lowercase() }
            .map { dept ->
                DepartmentEmployeeCount(
                    departmentId = dept.id,
                    departmentName = dept.name,
                    departmentCode = dept.code,
                    active = dept.isActive(),
                    employeeCount = empsByDept[dept.id]?.size ?: 0,
                    designationCount = desigsByDept[dept.id]?.size ?: 0,
                )
            }

        Result.success(
            OrgDashboardMetrics(
                totalDepartments = depts.size,
                activeDepartments = depts.count { it.isActive() },
                inactiveDepartments = depts.count { !it.isActive() },
                totalDesignations = desigs.size,
                activeDesignations = desigs.count { it.isActive() },
                inactiveDesignations = desigs.count { !it.isActive() },
                departmentEmployeeCounts = deptCounts,
                designationEmployeeCounts = empsByDesig,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, FirestorePaths.departments(hospitalId))
        Result.failure(e)
    }

    override suspend fun createDepartment(
        input: DepartmentFormInput,
        actorLabel: String,
    ): Result<Department> = try {
        val hospitalId = input.hospitalId.trim()
        val ctx = requireDepartmentManager(hospitalId)
        val validation = OrgManagementPolicy.validateDepartmentInput(input)
        if (!validation.isValid) {
            throw IllegalArgumentException(
                listOfNotNull(validation.nameError, validation.codeError, validation.descriptionError)
                    .firstOrNull() ?: "Invalid department details.",
            )
        }

        val deptId = OrgManagementPolicy.generateDepartmentId(hospitalId)
        val trimmedName = input.name.trim().replace(Regex("\\s+"), " ")
        val nameKey = OrgManagementPolicy.departmentNameIndexKey(validation.normalizedName)
        val codeKey = OrgManagementPolicy.departmentCodeIndexKey(validation.normalizedCode)
        val status = if (input.active) OrgStatus.ACTIVE.name else OrgStatus.INACTIVE.name

        val deptRef = db.document(FirestorePaths.departmentDoc(hospitalId, deptId))
        val nameIdxRef = db.document(FirestorePaths.deptNameIndexDoc(hospitalId, nameKey))
        val codeIdxRef = db.document(FirestorePaths.deptCodeIndexDoc(hospitalId, codeKey))

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "code" to validation.normalizedCode,
            "name" to trimmedName,
            "normalizedName" to validation.normalizedName,
            "normalizedCode" to validation.normalizedCode,
            "description" to input.description.trim().take(300).ifBlank { null },
            "headEmployeeId" to input.headEmployeeId.trim().take(128).ifBlank { null },
            "status" to status,
            "active" to input.active,
            "createdByUid" to ctx.uid,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        db.runTransaction { tx ->
            if (tx.get(nameIdxRef).exists()) {
                throw IllegalStateException("A department named \"$trimmedName\" already exists in this hospital.")
            }
            if (tx.get(codeIdxRef).exists()) {
                throw IllegalStateException("Department code \"${validation.normalizedCode}\" is already used in this hospital.")
            }
            tx.set(
                nameIdxRef,
                mapOf(
                    "hospitalId" to hospitalId,
                    "ownerId" to deptId,
                    "value" to validation.normalizedName,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                codeIdxRef,
                mapOf(
                    "hospitalId" to hospitalId,
                    "ownerId" to deptId,
                    "value" to validation.normalizedCode,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(deptRef, payload)
        }.await()

        recordOrgAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "DEPARTMENT_CREATED",
            entityType = "DEPARTMENT",
            entityId = deptId,
            summary = "Created department \"$trimmedName\" (${validation.normalizedCode}) by $actorLabel",
        )

        Result.success(
            Department(
                id = deptId,
                hospitalId = hospitalId,
                code = validation.normalizedCode,
                name = trimmedName,
                normalizedName = validation.normalizedName,
                normalizedCode = validation.normalizedCode,
                description = input.description.trim().take(300).ifBlank { null },
                headEmployeeId = input.headEmployeeId.trim().take(128).ifBlank { null },
                status = status,
                active = input.active,
                createdByUid = ctx.uid,
                updatedByUid = ctx.uid,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.departments(input.hospitalId))
        Result.failure(e)
    }

    override suspend fun updateDepartment(
        hospitalId: String,
        departmentId: String,
        input: DepartmentFormInput,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireDepartmentManager(hospitalId)
        val validation = OrgManagementPolicy.validateDepartmentInput(input)
        if (!validation.isValid) {
            throw IllegalArgumentException(
                listOfNotNull(validation.nameError, validation.codeError, validation.descriptionError)
                    .firstOrNull() ?: "Invalid department details.",
            )
        }

        val trimmedName = input.name.trim().replace(Regex("\\s+"), " ")
        val newNameKey = OrgManagementPolicy.departmentNameIndexKey(validation.normalizedName)
        val newCodeKey = OrgManagementPolicy.departmentCodeIndexKey(validation.normalizedCode)
        val deptRef = db.document(FirestorePaths.departmentDoc(hospitalId, departmentId))

        db.runTransaction { tx ->
            val snap = tx.get(deptRef)
            if (!snap.exists()) throw IllegalStateException("Department not found.")
            val oldNormName = snap.getString("normalizedName")
                ?: OrgManagementPolicy.normalizeName(snap.getString("name").orEmpty())
            val oldNormCode = snap.getString("normalizedCode")
                ?: OrgManagementPolicy.normalizeCode(snap.getString("code").orEmpty())

            if (oldNormName != validation.normalizedName) {
                val nRef = db.document(FirestorePaths.deptNameIndexDoc(hospitalId, newNameKey))
                val existingIdx = tx.get(nRef)
                if (existingIdx.exists() && existingIdx.getString("ownerId") != departmentId) {
                    throw IllegalStateException("A department named \"$trimmedName\" already exists in this hospital.")
                }
                if (!existingIdx.exists()) {
                    tx.set(
                        nRef,
                        mapOf(
                            "hospitalId" to hospitalId,
                            "ownerId" to departmentId,
                            "value" to validation.normalizedName,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            if (oldNormCode != validation.normalizedCode) {
                val cRef = db.document(FirestorePaths.deptCodeIndexDoc(hospitalId, newCodeKey))
                val existingIdx = tx.get(cRef)
                if (existingIdx.exists() && existingIdx.getString("ownerId") != departmentId) {
                    throw IllegalStateException("Department code \"${validation.normalizedCode}\" is already used in this hospital.")
                }
                if (!existingIdx.exists()) {
                    tx.set(
                        cRef,
                        mapOf(
                            "hospitalId" to hospitalId,
                            "ownerId" to departmentId,
                            "value" to validation.normalizedCode,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }

            tx.update(
                deptRef,
                mapOf(
                    "code" to validation.normalizedCode,
                    "name" to trimmedName,
                    "normalizedName" to validation.normalizedName,
                    "normalizedCode" to validation.normalizedCode,
                    "description" to input.description.trim().take(300).ifBlank { null },
                    "headEmployeeId" to input.headEmployeeId.trim().take(128).ifBlank { null },
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordOrgAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "DEPARTMENT_UPDATED",
            entityType = "DEPARTMENT",
            entityId = departmentId,
            summary = "Updated department \"$trimmedName\" (${validation.normalizedCode}) by $actorLabel",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.departmentDoc(hospitalId, departmentId))
        Result.failure(e)
    }

    override suspend fun setDepartmentActive(
        hospitalId: String,
        departmentId: String,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireDepartmentManager(hospitalId)
        val deptRef = db.document(FirestorePaths.departmentDoc(hospitalId, departmentId))
        val snap = deptRef.get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalStateException("Department not found.")
        val deptName = snap.getString("name").orEmpty()
        val newStatus = if (active) OrgStatus.ACTIVE.name else OrgStatus.INACTIVE.name

        deptRef.update(
            mapOf(
                "active" to active,
                "status" to newStatus,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordOrgAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = if (active) "DEPARTMENT_ACTIVATED" else "DEPARTMENT_DEACTIVATED",
            entityType = "DEPARTMENT",
            entityId = departmentId,
            summary = "${if (active) "Activated" else "Deactivated"} department \"$deptName\" ($actorLabel): ${reason.trim().ifEmpty { "status update" }}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.departmentDoc(hospitalId, departmentId))
        Result.failure(e)
    }

    override suspend fun createDesignation(
        input: DesignationFormInput,
        actorLabel: String,
    ): Result<Designation> = try {
        val hospitalId = input.hospitalId.trim()
        val ctx = requireDesignationManager(hospitalId)
        val validation = OrgManagementPolicy.validateDesignationInput(input)
        if (!validation.isValid) {
            throw IllegalArgumentException(
                listOfNotNull(
                    validation.departmentError,
                    validation.nameError,
                    validation.codeError,
                    validation.descriptionError,
                    validation.gradeLevelError,
                ).firstOrNull() ?: "Invalid designation details.",
            )
        }

        val deptId = input.departmentId.trim()
        val deptRef = db.document(FirestorePaths.departmentDoc(hospitalId, deptId))
        val deptSnap = deptRef.get(Source.SERVER).await()
        if (!deptSnap.exists() || deptSnap.getString("hospitalId") != hospitalId) {
            throw IllegalStateException("Selected department does not exist in this hospital.")
        }
        val deptStatus = OrgStatus.fromRaw(deptSnap.getString("status"), deptSnap.getBoolean("active") == true)
        if (deptStatus != OrgStatus.ACTIVE || deptSnap.getBoolean("active") != true) {
            throw IllegalStateException("Cannot create a designation under an inactive department.")
        }

        val desigId = OrgManagementPolicy.generateDesignationId(hospitalId)
        val trimmedTitle = input.name.trim().replace(Regex("\\s+"), " ")
        val nameKey = OrgManagementPolicy.designationNameIndexKey(deptId, validation.normalizedName)
        val codeKey = OrgManagementPolicy.designationCodeIndexKey(deptId, validation.normalizedCode)
        val status = if (input.active) OrgStatus.ACTIVE.name else OrgStatus.INACTIVE.name

        val desigRef = db.document(FirestorePaths.designationDoc(hospitalId, desigId))
        val nameIdxRef = db.document(FirestorePaths.desigNameIndexDoc(hospitalId, nameKey))
        val codeIdxRef = db.document(FirestorePaths.desigCodeIndexDoc(hospitalId, codeKey))

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "code" to validation.normalizedCode,
            "title" to trimmedTitle,
            "normalizedName" to validation.normalizedName,
            "normalizedCode" to validation.normalizedCode,
            "departmentId" to deptId,
            "description" to input.description.trim().take(300).ifBlank { null },
            "gradeLevel" to input.gradeLevel.coerceIn(1L, 20L),
            "status" to status,
            "active" to input.active,
            "createdByUid" to ctx.uid,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        db.runTransaction { tx ->
            if (tx.get(nameIdxRef).exists()) {
                throw IllegalStateException("Designation \"$trimmedTitle\" already exists in this department.")
            }
            if (tx.get(codeIdxRef).exists()) {
                throw IllegalStateException("Designation code \"${validation.normalizedCode}\" already exists in this department.")
            }
            tx.set(
                nameIdxRef,
                mapOf(
                    "hospitalId" to hospitalId,
                    "departmentId" to deptId,
                    "ownerId" to desigId,
                    "value" to validation.normalizedName,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                codeIdxRef,
                mapOf(
                    "hospitalId" to hospitalId,
                    "departmentId" to deptId,
                    "ownerId" to desigId,
                    "value" to validation.normalizedCode,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(desigRef, payload)
        }.await()

        recordOrgAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "DESIGNATION_CREATED",
            entityType = "DESIGNATION",
            entityId = desigId,
            summary = "Created designation \"$trimmedTitle\" (${validation.normalizedCode}) in dept $deptId by $actorLabel",
        )

        Result.success(
            Designation(
                id = desigId,
                hospitalId = hospitalId,
                code = validation.normalizedCode,
                title = trimmedTitle,
                normalizedName = validation.normalizedName,
                normalizedCode = validation.normalizedCode,
                departmentId = deptId,
                description = input.description.trim().take(300).ifBlank { null },
                gradeLevel = input.gradeLevel.coerceIn(1L, 20L),
                status = status,
                active = input.active,
                createdByUid = ctx.uid,
                updatedByUid = ctx.uid,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.designations(input.hospitalId))
        Result.failure(e)
    }

    override suspend fun updateDesignation(
        hospitalId: String,
        designationId: String,
        input: DesignationFormInput,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireDesignationManager(hospitalId)
        val validation = OrgManagementPolicy.validateDesignationInput(input)
        if (!validation.isValid) {
            throw IllegalArgumentException(
                listOfNotNull(
                    validation.departmentError,
                    validation.nameError,
                    validation.codeError,
                    validation.descriptionError,
                    validation.gradeLevelError,
                ).firstOrNull() ?: "Invalid designation details.",
            )
        }

        val deptId = input.departmentId.trim()
        val deptSnap = db.document(FirestorePaths.departmentDoc(hospitalId, deptId)).get(Source.SERVER).await()
        if (!deptSnap.exists() || deptSnap.getString("hospitalId") != hospitalId) {
            throw IllegalStateException("Selected department does not exist in this hospital.")
        }

        val trimmedTitle = input.name.trim().replace(Regex("\\s+"), " ")
        val newNameKey = OrgManagementPolicy.designationNameIndexKey(deptId, validation.normalizedName)
        val newCodeKey = OrgManagementPolicy.designationCodeIndexKey(deptId, validation.normalizedCode)
        val desigRef = db.document(FirestorePaths.designationDoc(hospitalId, designationId))

        db.runTransaction { tx ->
            val snap = tx.get(desigRef)
            if (!snap.exists()) throw IllegalStateException("Designation not found.")
            val oldDeptId = snap.getString("departmentId").orEmpty()
            val oldNormName = snap.getString("normalizedName")
                ?: OrgManagementPolicy.normalizeName(snap.getString("title").orEmpty())
            val oldNormCode = snap.getString("normalizedCode")
                ?: OrgManagementPolicy.normalizeCode(snap.getString("code").orEmpty())

            if (oldDeptId != deptId) {
                val targetDeptActive = deptSnap.getBoolean("active") == true &&
                    OrgStatus.fromRaw(deptSnap.getString("status"), true) == OrgStatus.ACTIVE
                if (!targetDeptActive) {
                    throw IllegalStateException("Cannot move a designation into an inactive department.")
                }
            }

            if (oldDeptId != deptId || oldNormName != validation.normalizedName) {
                val nRef = db.document(FirestorePaths.desigNameIndexDoc(hospitalId, newNameKey))
                val existingIdx = tx.get(nRef)
                if (existingIdx.exists() && existingIdx.getString("ownerId") != designationId) {
                    throw IllegalStateException("Designation \"$trimmedTitle\" already exists in this department.")
                }
                if (!existingIdx.exists()) {
                    tx.set(
                        nRef,
                        mapOf(
                            "hospitalId" to hospitalId,
                            "departmentId" to deptId,
                            "ownerId" to designationId,
                            "value" to validation.normalizedName,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            if (oldDeptId != deptId || oldNormCode != validation.normalizedCode) {
                val cRef = db.document(FirestorePaths.desigCodeIndexDoc(hospitalId, newCodeKey))
                val existingIdx = tx.get(cRef)
                if (existingIdx.exists() && existingIdx.getString("ownerId") != designationId) {
                    throw IllegalStateException("Designation code \"${validation.normalizedCode}\" already exists in this department.")
                }
                if (!existingIdx.exists()) {
                    tx.set(
                        cRef,
                        mapOf(
                            "hospitalId" to hospitalId,
                            "departmentId" to deptId,
                            "ownerId" to designationId,
                            "value" to validation.normalizedCode,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }

            tx.update(
                desigRef,
                mapOf(
                    "code" to validation.normalizedCode,
                    "title" to trimmedTitle,
                    "normalizedName" to validation.normalizedName,
                    "normalizedCode" to validation.normalizedCode,
                    "departmentId" to deptId,
                    "description" to input.description.trim().take(300).ifBlank { null },
                    "gradeLevel" to input.gradeLevel.coerceIn(1L, 20L),
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordOrgAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "DESIGNATION_UPDATED",
            entityType = "DESIGNATION",
            entityId = designationId,
            summary = "Updated designation \"$trimmedTitle\" (${validation.normalizedCode}) by $actorLabel",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.designationDoc(hospitalId, designationId))
        Result.failure(e)
    }

    override suspend fun setDesignationActive(
        hospitalId: String,
        designationId: String,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireDesignationManager(hospitalId)
        val desigRef = db.document(FirestorePaths.designationDoc(hospitalId, designationId))
        val snap = desigRef.get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalStateException("Designation not found.")
        val title = snap.getString("title").orEmpty()
        val newStatus = if (active) OrgStatus.ACTIVE.name else OrgStatus.INACTIVE.name

        desigRef.update(
            mapOf(
                "active" to active,
                "status" to newStatus,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordOrgAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = if (active) "DESIGNATION_ACTIVATED" else "DESIGNATION_DEACTIVATED",
            entityType = "DESIGNATION",
            entityId = designationId,
            summary = "${if (active) "Activated" else "Deactivated"} designation \"$title\" ($actorLabel): ${reason.trim().ifEmpty { "status update" }}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.designationDoc(hospitalId, designationId))
        Result.failure(e)
    }
}
