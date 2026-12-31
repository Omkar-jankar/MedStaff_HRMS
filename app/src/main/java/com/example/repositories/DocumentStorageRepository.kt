package com.example.repositories

import com.example.models.DocumentFileMetadata
import com.example.models.DocumentStorageStatus
import java.util.concurrent.ConcurrentHashMap

/**
 * Clean storage abstraction for employee documents so a trusted remote object storage
 * backend (outside Firebase Spark Free Plan) can be plugged in later without rewriting UI/domain code.
 */
interface DocumentStorageRepository {
    val isRemoteStorageConfigured: Boolean

    /**
     * Stages a user-selected local document URI safely in memory for the current session only.
     * NEVER uploads binaries to Firestore and NEVER exposes raw device file paths to other users.
     */
    suspend fun stageLocalDocument(
        documentId: String,
        metadata: DocumentFileMetadata,
    ): DocumentStorageStatus

    fun getLocalUriForCurrentSession(documentId: String): String?
    fun clearLocalUri(documentId: String)
}

/**
 * Spark-Free implementation: Firebase Storage is NOT configured.
 * Honestly reports `PENDING_STORAGE` for all staged files and never fakes a successful upload.
 */
class SparkPendingStorageRepository : DocumentStorageRepository {
    override val isRemoteStorageConfigured: Boolean = false
    private val sessionLocalUris = ConcurrentHashMap<String, String>()

    override suspend fun stageLocalDocument(
        documentId: String,
        metadata: DocumentFileMetadata,
    ): DocumentStorageStatus {
        if (metadata.localUri.isNotBlank()) {
            sessionLocalUris[documentId] = metadata.localUri
            return DocumentStorageStatus.PENDING_STORAGE
        }
        return DocumentStorageStatus.NONE
    }

    override fun getLocalUriForCurrentSession(documentId: String): String? =
        sessionLocalUris[documentId]

    override fun clearLocalUri(documentId: String) {
        sessionLocalUris.remove(documentId)
    }
}
