package com.example.domain.usecase

import com.example.utils.IdGenerator

enum class ConflictStrategy {
    SERVER_TIMESTAMP_WINS,
    APPEND_ONLY_IMMUTABLE,
    TERMINAL_STATE_LOCK,
}

data class SyncPlan(
    val idempotencyKey: String,
    val clientOperationId: String,
    val strategy: ConflictStrategy,
)

class SyncConflictPolicy {
    fun createPlan(
        hospitalId: String,
        collection: String,
        documentId: String,
        operationType: String,
        existingClientOperationId: String? = null,
    ): SyncPlan {
        val opId = existingClientOperationId?.takeIf { IdGenerator.isSafeFirestoreId(it) }
            ?: IdGenerator.newOperationId(collection.take(4))
        val key = IdGenerator.buildIdempotencyKey(
            hospitalId = hospitalId,
            collection = collection,
            documentId = documentId,
            operationType = operationType,
            clientOperationId = opId,
        )
        val strategy = when (collection) {
            "auditLogs" -> ConflictStrategy.APPEND_ONLY_IMMUTABLE
            "leave", "payroll" -> ConflictStrategy.TERMINAL_STATE_LOCK
            else -> ConflictStrategy.SERVER_TIMESTAMP_WINS
        }
        return SyncPlan(
            idempotencyKey = key,
            clientOperationId = opId,
            strategy = strategy,
        )
    }

    fun shouldRetry(retryCount: Int, maxRetries: Int = 5): Boolean = retryCount < maxRetries
}
