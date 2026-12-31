package com.example.repositories

import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException

/**
 * Abstract tenant-safe base repository for future Phase 2+ Hospital HRMS modules.
 * Enforces fail-fast authenticated UID and validated HospitalId before any Firestore operation.
 */
abstract class BaseHospitalRepository(
    protected val db: FirebaseFirestore,
    protected val auth: FirebaseAuth,
) {
    protected fun requireUserId(): String =
        auth.currentUser?.uid
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Authenticated user session is required before accessing hospital data.")

    protected fun requireHospitalId(hospitalId: String): String {
        val trimmed = hospitalId.trim()
        require(IdGenerator.isSafeFirestoreId(trimmed)) {
            "A valid hospitalId is required for tenant-isolated operations."
        }
        return trimmed
    }

    protected suspend fun <T> executeFirestoreCall(
        operationType: OperationType,
        path: String,
        block: suspend () -> T,
    ): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, operationType, path)
            Result.failure(e)
        }
}
