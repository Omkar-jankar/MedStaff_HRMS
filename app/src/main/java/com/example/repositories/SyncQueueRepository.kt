package com.example.repositories

import com.example.data.local.SyncOperationStatus
import com.example.data.local.SyncQueueDao
import com.example.data.local.SyncQueueEntity
import com.example.domain.usecase.SyncConflictPolicy
import kotlinx.coroutines.flow.Flow

interface SyncQueueRepository {
    fun observePendingCount(): Flow<Int>
    suspend fun enqueueIdempotent(
        hospitalId: String,
        collectionName: String,
        documentId: String,
        operationType: String,
        payloadSummary: String,
        existingClientOperationId: String? = null,
    ): Boolean
    suspend fun getPendingForHospital(hospitalId: String): List<SyncQueueEntity>
    suspend fun markSynced(localId: Long)
    suspend fun markRetryableFailure(localId: Long, currentRetryCount: Int)
}

class RoomSyncQueueRepository(
    private val dao: SyncQueueDao,
    private val conflictPolicy: SyncConflictPolicy = SyncConflictPolicy(),
) : SyncQueueRepository {

    override fun observePendingCount(): Flow<Int> = dao.observePendingCount()

    override suspend fun enqueueIdempotent(
        hospitalId: String,
        collectionName: String,
        documentId: String,
        operationType: String,
        payloadSummary: String,
        existingClientOperationId: String?,
    ): Boolean {
        val plan = conflictPolicy.createPlan(
            hospitalId = hospitalId,
            collection = collectionName,
            documentId = documentId,
            operationType = operationType,
            existingClientOperationId = existingClientOperationId,
        )
        val now = System.currentTimeMillis()
        val entity = SyncQueueEntity(
            idempotencyKey = plan.idempotencyKey,
            clientOperationId = plan.clientOperationId,
            hospitalId = hospitalId,
            collectionName = collectionName,
            documentId = documentId,
            operationType = operationType,
            payloadSummary = payloadSummary,
            status = SyncOperationStatus.PENDING.name,
            retryCount = 0,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        // Returns -1L if idempotency_key already exists (prevents duplicate sync writes)
        return dao.enqueueIfAbsent(entity) != -1L
    }

    override suspend fun getPendingForHospital(hospitalId: String): List<SyncQueueEntity> =
        dao.getPendingForHospital(hospitalId)

    override suspend fun markSynced(localId: Long) {
        dao.updateStatus(
            localId = localId,
            newStatus = SyncOperationStatus.SYNCED.name,
            retryCount = 0,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun markRetryableFailure(localId: Long, currentRetryCount: Int) {
        val nextRetry = currentRetryCount + 1
        val nextStatus = if (conflictPolicy.shouldRetry(nextRetry)) {
            SyncOperationStatus.FAILED_RETRYABLE
        } else {
            SyncOperationStatus.CONFLICT
        }
        dao.updateStatus(
            localId = localId,
            newStatus = nextStatus.name,
            retryCount = nextRetry,
            updatedAtMs = System.currentTimeMillis(),
        )
    }
}
