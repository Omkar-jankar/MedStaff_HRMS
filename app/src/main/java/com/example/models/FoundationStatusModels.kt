package com.example.models

enum class CheckState {
    VERIFIED,
    READY,
    PENDING_PHASE_2,
    OFFLINE,
    ERROR,
}

data class DiagnosticCheck(
    val id: String,
    val titleResKey: String,
    val detail: String,
    val state: CheckState,
)

data class SchemaCollectionSpec(
    val name: String,
    val pathTemplate: String,
    val isolationScope: String,
    val requiredFields: List<String>,
    val optionalFields: List<String>,
    val securityHighlights: String,
    val supportsOfflineIdempotency: Boolean,
)

data class SecurityControlSpec(
    val id: String,
    val titleResKey: String,
    val descriptionResKey: String,
    val enforced: Boolean,
)

data class FoundationSnapshot(
    val firebaseInitialized: Boolean,
    val firebaseProjectId: String,
    val firestoreDatabaseId: String,
    val firestoreConnectedState: CheckState,
    val firestoreStatusMessage: String,
    val offlinePersistenceEnabled: Boolean,
    val offlineCacheSizeBytes: Long,
    val authSdkPrepared: Boolean,
    val fcmSdkPrepared: Boolean,
    val isOnline: Boolean,
    val pendingSyncOperations: Int,
    val activeHospitalCountNote: String,
    val lastCheckedLabel: String,
)
