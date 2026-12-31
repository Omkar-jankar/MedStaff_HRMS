package com.example.domain.usecase

import com.example.models.FoundationSnapshot
import com.example.repositories.FoundationRepository
import com.example.repositories.SyncQueueRepository
import kotlinx.coroutines.flow.first

class VerifyFoundationUseCase(
    private val foundationRepository: FoundationRepository,
    private val syncQueueRepository: SyncQueueRepository,
) {
    suspend operator fun invoke(): FoundationSnapshot {
        val pendingCount = runCatching { syncQueueRepository.observePendingCount().first() }
            .getOrDefault(0)
        return foundationRepository.runDiagnostics(pendingSyncOperations = pendingCount)
    }
}
