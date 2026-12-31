package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.EmployeeManagementPolicy
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeCreateOutcome
import com.example.models.EmployeeDuplicateMatch
import com.example.models.EmployeeDuplicateReason
import com.example.models.EmployeeFormInput
import com.example.models.EmployeeRehireInput
import com.example.models.EmploymentStatus
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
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

interface EmployeeManagementRepository {
    fun observeEmployees(hospitalId: String, limitCount: Long = 50): Flow<List<Employee>>
    fun observeEmployee(hospitalId: String, employeeId: String): Flow<Employee?>
    fun observeEmployeeAuditLogs(hospitalId: String, employeeId: String, limitCount: Long = 40): Flow<List<AuditLog>>
    suspend fun fetchCallerEmployeePermissions(hospitalId: String): Result<Boolean>

    suspend fun findRehireCandidate(
        hospitalId: String,
        mobile: String,
        email: String,
    ): Employee?

    suspend fun createEmployee(
        input: EmployeeFormInput,
        department: Department?,
        designation: Designation?,
        actorLabel: String,
    ): Result<EmployeeCreateOutcome>

    suspend fun updateEmployee(
        hospitalId: String,
        employeeId: String,
        input: EmployeeFormInput,
        department: Department?,
        designation: Designation?,
        actorLabel: String,
    ): Result<Unit>

    suspend fun setEmployeeActive(
        hospitalId: String,
        employeeId: String,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun rehireEmployee(
        hospitalId: String,
        employeeId: String,
        input: EmployeeRehireInput,
        department: Department?,
        designation: Designation?,
        actorLabel: String,
    ): Result<Unit>
}

/**
 * Multi-tenant Phase 8 Employee Management repository.
 *
 * Security & Spark-plan notes:
 * - `AUTH_BACKEND_BASE_URL` is NOT_CONFIGURED: no passwords or Firebase Auth users are
 *   created client-side. New employee profiles are saved with `provisioningStatus=PENDING_BACKEND`
 *   and `loginActive=false`.
 * - Global duplicate prevention atomically checks & reserves `globalUserIdIndex`,
 *   `globalMobileIndex`, and `globalEmailIndex` via Firestore transactions (plus read-checks
 *   against `adminUserIdIndex` / `adminEmailIndex` when permitted).
 * - Profile photos are NOT uploaded to Firebase Storage (not configured/Spark-free). Local
 *   Photo Picker URIs are retained with `profilePhotoUploadStatus=PENDING_STORAGE`.
 * - Permanent deletion of employees is intentionally omitted; use deactivate & rehire.
 */
class FirebaseEmployeeManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : EmployeeManagementRepository {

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
            HrPermissions(employeeProfileMgmt = true)
        } else {
            HrPermissions()
        }
        return CallerContext(uid, role, hospitalId, role == UserRole.HOSPITAL_ADMIN, adminPerms)
    }

    private suspend fun requireEmployeeManager(targetHospitalId: String): CallerContext {
        val ctx = fetchCallerContext(targetHospitalId)
        if (!EmployeeManagementPolicy.canManageEmployees(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to manage employee profiles in this hospital.")
        }
        return ctx
    }

    private suspend fun recordEmployeeAudit(
        hospitalId: String,
        actorUid: String,
        actorRole: UserRole,
        action: String,
        employeeId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val data = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to action.take(80),
            "entityType" to "EMPLOYEE",
            "entityId" to employeeId.take(128),
            "summary" to "[$actorRole] $summary".take(300),
            "clientOperationId" to IdGenerator.newOperationId("emp_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(data).await()
        }
    }

    override suspend fun fetchCallerEmployeePermissions(hospitalId: String): Result<Boolean> = try {
        val ctx = fetchCallerContext(hospitalId)
        Result.success(
            EmployeeManagementPolicy.canManageEmployees(
                ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    override fun observeEmployees(hospitalId: String, limitCount: Long): Flow<List<Employee>> =
        db.collection(FirestorePaths.employees(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount.coerceIn(1L, 300L))
            .snapshots()
            .map { snap ->
                snap.toObjects(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.employees(hospitalId))
                }
                throw error
            }

    override fun observeEmployee(hospitalId: String, employeeId: String): Flow<Employee?> =
        db.document(FirestorePaths.employeeDoc(hospitalId, employeeId))
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.employeeDoc(hospitalId, employeeId))
                }
                throw error
            }

    override fun observeEmployeeAuditLogs(
        hospitalId: String,
        employeeId: String,
        limitCount: Long,
    ): Flow<List<AuditLog>> =
        db.collection(FirestorePaths.auditLogs(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount.coerceIn(1L, 120L))
            .snapshots()
            .map { snap ->
                snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.entityType == "EMPLOYEE" && it.entityId == employeeId }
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

    override suspend fun findRehireCandidate(
        hospitalId: String,
        mobile: String,
        email: String,
    ): Employee? {
        val normMobile = EmployeeManagementPolicy.normalizeMobile(mobile)
        val normEmail = EmployeeManagementPolicy.normalizeEmail(email).takeIf { it.isNotBlank() }
        if (normMobile == null && normEmail == null) return null

        val snap = runCatching {
            db.collection(FirestorePaths.employees(hospitalId)).get(Source.SERVER).await()
        }.getOrNull() ?: return null

        return snap.toObjects(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .firstOrNull { emp ->
                EmployeeManagementPolicy.isVerifiedRehireCandidate(emp, normMobile, normEmail)
            }
    }

    override suspend fun createEmployee(
        input: EmployeeFormInput,
        department: Department?,
        designation: Designation?,
        actorLabel: String,
    ): Result<EmployeeCreateOutcome> = try {
        val hospitalId = input.hospitalId.trim()
        val ctx = requireEmployeeManager(hospitalId)
        val validation = EmployeeManagementPolicy.validateInput(
            input = input,
            department = department,
            designation = designation,
            isEdit = false,
        )
        if (!validation.isValid) {
            val firstError = listOfNotNull(
                validation.employeeCodeError,
                validation.fullNameError,
                validation.mobileError,
                validation.emailError,
                validation.dateOfBirthError,
                validation.genderError,
                validation.addressError,
                validation.departmentError,
                validation.designationError,
                validation.joiningDateError,
                validation.salaryRefError,
            ).firstOrNull() ?: "Invalid employee details."
            throw IllegalArgumentException(firstError)
        }

        val empIdKey = EmployeeManagementPolicy.employeeIdIndexKey(validation.normalizedEmployeeCode)
        val mobileKey = EmployeeManagementPolicy.mobileIndexKey(validation.normalizedMobile)
        val emailKey = EmployeeManagementPolicy.emailIndexKey(validation.normalizedEmail)

        // Best-effort check against Super Admin / Hospital Admin uniqueness indexes (Phase 3)
        val adminUidDup = runCatching {
            db.document(FirestorePaths.adminUserIdIndexDoc(empIdKey)).get(Source.SERVER).await().exists()
        }.getOrDefault(false)
        if (adminUidDup) {
            recordEmployeeAudit(
                hospitalId, ctx.uid, ctx.role, "DUPLICATE_REGISTRATION_REJECTED",
                validation.normalizedEmployeeCode,
                "Rejected duplicate Employee ID ${validation.normalizedEmployeeCode} (matches admin index)",
            )
            return Result.success(
                EmployeeCreateOutcome.DuplicateFound(
                    EmployeeDuplicateMatch(
                        reason = EmployeeDuplicateReason.ADMIN_USER_ID,
                        matchedValue = validation.normalizedEmployeeCode,
                        message = "This Employee ID conflicts with an existing admin User ID. Please regenerate.",
                    ),
                ),
            )
        }
        val adminEmailDup = runCatching {
            db.document(FirestorePaths.adminEmailIndexDoc(emailKey)).get(Source.SERVER).await().exists()
        }.getOrDefault(false)
        if (adminEmailDup) {
            recordEmployeeAudit(
                hospitalId, ctx.uid, ctx.role, "DUPLICATE_REGISTRATION_REJECTED",
                validation.normalizedEmployeeCode,
                "Rejected duplicate email ${validation.normalizedEmail} (matches admin index)",
            )
            return Result.success(
                EmployeeCreateOutcome.DuplicateFound(
                    EmployeeDuplicateMatch(
                        reason = EmployeeDuplicateReason.ADMIN_EMAIL,
                        matchedValue = validation.normalizedEmail,
                        message = "This email address is already registered to an admin account.",
                    ),
                ),
            )
        }

        val empDocId = IdGenerator.newOperationId("emp").take(64)
        val empRef = db.document(FirestorePaths.employeeDoc(hospitalId, empDocId))
        val idIdxRef = db.document(FirestorePaths.globalUserIdIndexDoc(empIdKey))
        val mobileIdxRef = db.document(FirestorePaths.globalMobileIndexDoc(mobileKey))
        val emailIdxRef = db.document(FirestorePaths.globalEmailIndexDoc(emailKey))

        val photoStatus = EmployeeManagementPolicy.resolvePhotoUploadStatus(input.profilePhotoLocalUri)
        val empStatus = if (input.active) EmploymentStatus.ACTIVE.name else EmploymentStatus.RESIGNED.name

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            // Placeholder account binding until AUTH_BACKEND_BASE_URL provisions real Auth UID
            "userId" to "pending_${empDocId}".take(64),
            "employeeCode" to validation.normalizedEmployeeCode,
            "fullName" to input.fullName.trim(),
            "departmentId" to input.departmentId.trim(),
            "designationId" to input.designationId.trim(),
            "employmentStatus" to empStatus,
            "joiningDateIso" to input.joiningDateIso.trim(),
            "email" to validation.normalizedEmail,
            "phone" to validation.normalizedMobile,
            "mobileNormalized" to validation.normalizedMobile,
            "emailLower" to validation.normalizedEmail,
            "dateOfBirthIso" to input.dateOfBirthIso.trim().ifBlank { null },
            "gender" to input.gender.trim().ifBlank { null },
            "address" to input.address.trim().take(300).ifBlank { null },
            "employmentType" to input.employmentType.name,
            "profilePhotoLocalUri" to input.profilePhotoLocalUri?.trim()?.ifBlank { null },
            "profilePhotoUploadStatus" to photoStatus.name,
            "salaryStructureRef" to input.salaryStructureRef.trim().take(80).ifBlank { null },
            "provisioningStatus" to HrAccountStatus.PENDING_BACKEND.name,
            "loginActive" to false,
            "active" to input.active,
            "rejoinedAtIso" to null,
            "rehireHistory" to emptyList<String>(),
            "createdByUid" to ctx.uid,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        var duplicateDetected: EmployeeDuplicateMatch? = null

        db.runTransaction { tx ->
            if (tx.get(idIdxRef).exists()) {
                duplicateDetected = EmployeeDuplicateMatch(
                    reason = EmployeeDuplicateReason.EMPLOYEE_ID,
                    matchedValue = validation.normalizedEmployeeCode,
                    message = "Employee ID ${validation.normalizedEmployeeCode} is already registered. Please regenerate.",
                )
                return@runTransaction
            }
            if (tx.get(mobileIdxRef).exists()) {
                duplicateDetected = EmployeeDuplicateMatch(
                    reason = EmployeeDuplicateReason.MOBILE,
                    matchedValue = validation.normalizedMobile,
                    message = "Mobile number ${validation.normalizedMobile} is already registered across platform accounts.",
                )
                return@runTransaction
            }
            if (tx.get(emailIdxRef).exists()) {
                duplicateDetected = EmployeeDuplicateMatch(
                    reason = EmployeeDuplicateReason.EMAIL,
                    matchedValue = validation.normalizedEmail,
                    message = "Email ${validation.normalizedEmail} is already registered across platform accounts.",
                )
                return@runTransaction
            }

            tx.set(
                idIdxRef,
                mapOf(
                    "value" to validation.normalizedEmployeeCode,
                    "role" to UserRole.EMPLOYEE.name,
                    "hospitalId" to hospitalId,
                    "ownerId" to empDocId,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                mobileIdxRef,
                mapOf(
                    "value" to validation.normalizedMobile,
                    "role" to UserRole.EMPLOYEE.name,
                    "hospitalId" to hospitalId,
                    "ownerId" to empDocId,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                emailIdxRef,
                mapOf(
                    "value" to validation.normalizedEmail,
                    "role" to UserRole.EMPLOYEE.name,
                    "hospitalId" to hospitalId,
                    "ownerId" to empDocId,
                    "createdByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(empRef, payload)
        }.await()

        duplicateDetected?.let { dup ->
            val candidate = if (dup.reason == EmployeeDuplicateReason.MOBILE || dup.reason == EmployeeDuplicateReason.EMAIL) {
                findRehireCandidate(hospitalId, validation.normalizedMobile, validation.normalizedEmail)
            } else null
            recordEmployeeAudit(
                hospitalId = hospitalId,
                actorUid = ctx.uid,
                actorRole = ctx.role,
                action = "DUPLICATE_REGISTRATION_REJECTED",
                employeeId = validation.normalizedEmployeeCode,
                summary = "Duplicate ${dup.reason.name} rejected (${dup.matchedValue}) by $actorLabel; rehireEligible=${candidate != null}",
            )
            return Result.success(
                EmployeeCreateOutcome.DuplicateFound(dup.copy(rehireCandidate = candidate)),
            )
        }

        recordEmployeeAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "EMPLOYEE_CREATED",
            employeeId = empDocId,
            summary = "Created employee ${validation.normalizedEmployeeCode} (${input.fullName.trim()}) as PENDING_BACKEND by $actorLabel",
        )
        recordEmployeeAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "ACCOUNT_PROVISIONING_STATUS_CHANGED",
            employeeId = empDocId,
            summary = "Provisioning status set to PENDING_BACKEND (loginActive=false; AUTH_BACKEND_BASE_URL NOT_CONFIGURED)",
        )

        val created = Employee(
            id = empDocId,
            hospitalId = hospitalId,
            userId = "pending_$empDocId".take(64),
            employeeCode = validation.normalizedEmployeeCode,
            fullName = input.fullName.trim(),
            departmentId = input.departmentId.trim(),
            designationId = input.designationId.trim(),
            employmentStatus = empStatus,
            joiningDateIso = input.joiningDateIso.trim(),
            email = validation.normalizedEmail,
            phone = validation.normalizedMobile,
            mobileNormalized = validation.normalizedMobile,
            emailLower = validation.normalizedEmail,
            dateOfBirthIso = input.dateOfBirthIso.trim().ifBlank { null },
            gender = input.gender.trim().ifBlank { null },
            address = input.address.trim().take(300).ifBlank { null },
            employmentType = input.employmentType.name,
            profilePhotoLocalUri = input.profilePhotoLocalUri?.trim()?.ifBlank { null },
            profilePhotoUploadStatus = photoStatus.name,
            salaryStructureRef = input.salaryStructureRef.trim().take(80).ifBlank { null },
            provisioningStatus = HrAccountStatus.PENDING_BACKEND.name,
            loginActive = false,
            active = input.active,
            createdByUid = ctx.uid,
            updatedByUid = ctx.uid,
        )
        Result.success(
            EmployeeCreateOutcome.CreatedPendingBackend(
                employee = created,
                message = "Employee ${validation.normalizedEmployeeCode} saved with PENDING_BACKEND login status. No password was generated on device.",
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.employees(input.hospitalId))
        Result.failure(e)
    }

    override suspend fun updateEmployee(
        hospitalId: String,
        employeeId: String,
        input: EmployeeFormInput,
        department: Department?,
        designation: Designation?,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireEmployeeManager(hospitalId)
        val empRef = db.document(FirestorePaths.employeeDoc(hospitalId, employeeId))
        val existingSnap = empRef.get(Source.SERVER).await()
        if (!existingSnap.exists()) throw IllegalStateException("Employee record not found.")

        val existingDeptId = existingSnap.getString("departmentId").orEmpty()
        val existingDesigId = existingSnap.getString("designationId").orEmpty()
        val oldMobile = existingSnap.getString("mobileNormalized")
            ?: existingSnap.getString("phone")?.let { EmployeeManagementPolicy.normalizeMobile(it) }.orEmpty()
        val oldEmail = existingSnap.getString("emailLower")
            ?: existingSnap.getString("email")?.let { EmployeeManagementPolicy.normalizeEmail(it) }.orEmpty()

        val validation = EmployeeManagementPolicy.validateInput(
            input = input,
            department = department,
            designation = designation,
            isEdit = true,
            existingDepartmentId = existingDeptId,
            existingDesignationId = existingDesigId,
        )
        if (!validation.isValid) {
            val firstError = listOfNotNull(
                validation.fullNameError,
                validation.mobileError,
                validation.emailError,
                validation.dateOfBirthError,
                validation.genderError,
                validation.addressError,
                validation.departmentError,
                validation.designationError,
                validation.joiningDateError,
                validation.salaryRefError,
            ).firstOrNull() ?: "Invalid employee details."
            throw IllegalArgumentException(firstError)
        }

        val newMobileKey = EmployeeManagementPolicy.mobileIndexKey(validation.normalizedMobile)
        val newEmailKey = EmployeeManagementPolicy.emailIndexKey(validation.normalizedEmail)
        val photoStatus = EmployeeManagementPolicy.resolvePhotoUploadStatus(input.profilePhotoLocalUri)

        db.runTransaction { tx ->
            if (oldMobile != validation.normalizedMobile) {
                val mRef = db.document(FirestorePaths.globalMobileIndexDoc(newMobileKey))
                val idx = tx.get(mRef)
                if (idx.exists() && idx.getString("ownerId") != employeeId) {
                    throw IllegalStateException("Duplicate mobile number: ${validation.normalizedMobile} is already registered.")
                }
                if (!idx.exists()) {
                    tx.set(
                        mRef,
                        mapOf(
                            "value" to validation.normalizedMobile,
                            "role" to UserRole.EMPLOYEE.name,
                            "hospitalId" to hospitalId,
                            "ownerId" to employeeId,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            if (oldEmail != validation.normalizedEmail) {
                val eRef = db.document(FirestorePaths.globalEmailIndexDoc(newEmailKey))
                val idx = tx.get(eRef)
                if (idx.exists() && idx.getString("ownerId") != employeeId) {
                    throw IllegalStateException("Duplicate email: ${validation.normalizedEmail} is already registered.")
                }
                if (!idx.exists()) {
                    tx.set(
                        eRef,
                        mapOf(
                            "value" to validation.normalizedEmail,
                            "role" to UserRole.EMPLOYEE.name,
                            "hospitalId" to hospitalId,
                            "ownerId" to employeeId,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }

            tx.update(
                empRef,
                mapOf(
                    "fullName" to input.fullName.trim(),
                    "departmentId" to input.departmentId.trim(),
                    "designationId" to input.designationId.trim(),
                    "joiningDateIso" to input.joiningDateIso.trim(),
                    "email" to validation.normalizedEmail,
                    "phone" to validation.normalizedMobile,
                    "mobileNormalized" to validation.normalizedMobile,
                    "emailLower" to validation.normalizedEmail,
                    "dateOfBirthIso" to input.dateOfBirthIso.trim().ifBlank { null },
                    "gender" to input.gender.trim().ifBlank { null },
                    "address" to input.address.trim().take(300).ifBlank { null },
                    "employmentType" to input.employmentType.name,
                    "profilePhotoLocalUri" to input.profilePhotoLocalUri?.trim()?.ifBlank { null },
                    "profilePhotoUploadStatus" to photoStatus.name,
                    "salaryStructureRef" to input.salaryStructureRef.trim().take(80).ifBlank { null },
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordEmployeeAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "EMPLOYEE_UPDATED",
            employeeId = employeeId,
            summary = "Updated employee profile (Employee ID preserved) by $actorLabel",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.employeeDoc(hospitalId, employeeId))
        Result.failure(e)
    }

    override suspend fun setEmployeeActive(
        hospitalId: String,
        employeeId: String,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireEmployeeManager(hospitalId)
        val empRef = db.document(FirestorePaths.employeeDoc(hospitalId, employeeId))
        val snap = empRef.get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalStateException("Employee record not found.")

        val empCode = snap.getString("employeeCode").orEmpty()
        val newStatus = if (active) EmploymentStatus.ACTIVE.name else EmploymentStatus.RESIGNED.name
        empRef.update(
            mapOf(
                "active" to active,
                "employmentStatus" to newStatus,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordEmployeeAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = if (active) "EMPLOYEE_ACTIVATED" else "EMPLOYEE_DEACTIVATED",
            employeeId = employeeId,
            summary = "${if (active) "Activated" else "Deactivated"} employee $empCode ($actorLabel): ${reason.trim().ifEmpty { "status update" }}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.employeeDoc(hospitalId, employeeId))
        Result.failure(e)
    }

    override suspend fun rehireEmployee(
        hospitalId: String,
        employeeId: String,
        input: EmployeeRehireInput,
        department: Department?,
        designation: Designation?,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireEmployeeManager(hospitalId)
        val empRef = db.document(FirestorePaths.employeeDoc(hospitalId, employeeId))
        val snap = empRef.get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalStateException("Employee record not found.")
        val current = snap.toObject(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Unable to read existing employee record.")
        if (current.isRecordActive()) {
            throw IllegalStateException("Employee is already active.")
        }

        val orgCheck = com.example.domain.usecase.OrgManagementPolicy.validateEmployeeOrgSelection(
            hospitalId, department, designation,
        )
        if (orgCheck is com.example.models.OrgSelectionValidationResult.Invalid) {
            throw IllegalArgumentException(orgCheck.message)
        }
        if (!com.example.domain.usecase.HrAccountPolicy.isValidJoiningDateIso(input.rejoinDateIso)) {
            throw IllegalArgumentException("Enter a valid rejoining date (YYYY-MM-DD).")
        }

        val entry = EmployeeManagementPolicy.buildRehireHistoryEntry(
            rejoinDateIso = input.rejoinDateIso,
            departmentId = input.departmentId,
            designationId = input.designationId,
            actorLabel = actorLabel,
            note = input.note,
        )
        val updatedHistory = (current.rehireHistory + entry).takeLast(20)

        empRef.update(
            mapOf(
                "active" to true,
                "employmentStatus" to EmploymentStatus.ACTIVE.name,
                "departmentId" to input.departmentId.trim(),
                "designationId" to input.designationId.trim(),
                "employmentType" to input.employmentType.name,
                "salaryStructureRef" to input.salaryStructureRef.trim().take(80).ifBlank { current.salaryStructureRef },
                "joiningDateIso" to input.rejoinDateIso.trim(),
                "rejoinedAtIso" to input.rejoinDateIso.trim(),
                "rehireHistory" to updatedHistory,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordEmployeeAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "EMPLOYEE_REACTIVATED",
            employeeId = employeeId,
            summary = "Rehired existing employee ${current.employeeCode} (ID preserved) on ${input.rejoinDateIso} by $actorLabel",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.employeeDoc(hospitalId, employeeId))
        Result.failure(e)
    }
}
