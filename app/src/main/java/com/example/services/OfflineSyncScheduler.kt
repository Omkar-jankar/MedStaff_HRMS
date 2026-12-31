package com.example.services

import com.example.core.NetworkMonitor
import com.example.repositories.SyncQueueRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class SyncReadinessState(
    val isOnline: Boolean,
    val pendingOperations: Int,
) {
    val canFlushNow: Boolean
        get() = isOnline && pendingOperations > 0
}

/**
 * Phase 1 offline synchronization coordinator contract.
 * Monitors connectivity + Room idempotent outbox without triggering unauthenticated Firestore writes.
 */
class OfflineSyncScheduler(
    private val networkMonitor: NetworkMonitor,
    private val syncQueueRepository: SyncQueueRepository,
) {
    fun observeReadiness(): Flow<SyncReadinessState> =
        combine(
            networkMonitor.isOnline,
            syncQueueRepository.observePendingCount(),
        ) { online, pending ->
            SyncReadinessState(isOnline = online, pendingOperations = pending)
        }
}
