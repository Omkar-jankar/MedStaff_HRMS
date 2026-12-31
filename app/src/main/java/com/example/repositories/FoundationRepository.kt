package com.example.repositories

import android.content.Context
import com.example.core.AppConfig
import com.example.core.NetworkMonitor
import com.example.data.remote.FirestorePaths
import com.example.data.remote.FirestoreProvider
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.models.CheckState
import com.example.models.FoundationSnapshot
import com.example.utils.DateTimeUtils
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

interface FoundationRepository {
    suspend fun runDiagnostics(pendingSyncOperations: Int): FoundationSnapshot
}

class FirebaseFoundationRepository(
    private val context: Context,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val networkMonitor: NetworkMonitor,
) : FoundationRepository {

    override suspend fun runDiagnostics(pendingSyncOperations: Int): FoundationSnapshot {
        val firebaseApp = runCatching { FirebaseApp.getInstance() }.getOrNull()
        val projectId = firebaseApp?.options?.projectId.orEmpty()
        val databaseId = AppConfig.resolveFirestoreDatabaseId(context)
        val persistenceEnabled = runCatching {
            FirestoreProvider.isPersistenceEnabled(firestore)
        }.getOrDefault(false)
        val isOnline = runCatching { networkMonitor.isCurrentlyOnline() }.getOrDefault(false)
        val fcmPrepared = runCatching { FirebaseMessaging.getInstance() }.isSuccess
        val authPrepared = auth.app.name.isNotBlank()

        val (connectionState, statusMessage) = if (firebaseApp == null) {
            CheckState.ERROR to "FirebaseApp not initialized"
        } else if (!isOnline) {
            CheckState.OFFLINE to "Offline — persistent cache active"
        } else {
            probeNamedDatabase(databaseId)
        }

        return FoundationSnapshot(
            firebaseInitialized = firebaseApp != null,
            firebaseProjectId = projectId.ifBlank { "unconfigured" },
            firestoreDatabaseId = databaseId,
            firestoreConnectedState = connectionState,
            firestoreStatusMessage = statusMessage,
            offlinePersistenceEnabled = persistenceEnabled,
            offlineCacheSizeBytes = AppConfig.OFFLINE_CACHE_SIZE_BYTES,
            authSdkPrepared = authPrepared,
            fcmSdkPrepared = fcmPrepared,
            isOnline = isOnline,
            pendingSyncOperations = pendingSyncOperations,
            activeHospitalCountNote = "Phase 1 — zero production data seeded",
            lastCheckedLabel = DateTimeUtils.formatEpochMillis(System.currentTimeMillis()),
        )
    }

    /**
     * Zero-leak server reachability probe against the named Firestore database.
     * Because security rules deny all unauthenticated reads by default, receiving
     * PERMISSION_DENIED proves both live Firestore reachability AND active rule enforcement.
     */
    private suspend fun probeNamedDatabase(databaseId: String): Pair<CheckState, String> {
        val probePath = "${FirestorePaths.HOSPITALS}/connectivity_probe_phase1"
        return try {
            firestore.document(probePath).get(Source.SERVER).await()
            CheckState.VERIFIED to "Connected ($databaseId)"
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    CheckState.VERIFIED to "Reachable — zero-trust deny rules active"
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    CheckState.OFFLINE to "Server unreachable — local cache ready"
                FirebaseFirestoreException.Code.NOT_FOUND -> {
                    handleFirestoreError(e, OperationType.GET, probePath)
                    CheckState.ERROR to "Named database not found"
                }
                else -> {
                    handleFirestoreError(e, OperationType.GET, probePath)
                    CheckState.ERROR to (e.localizedMessage ?: "Firestore check failed (${e.code})")
                }
            }
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, probePath)
            CheckState.OFFLINE to (e.localizedMessage ?: "Connection probe deferred")
        }
    }
}
