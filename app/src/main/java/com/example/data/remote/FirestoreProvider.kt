package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.core.AppConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings

object FirestoreProvider {
    private const val TAG = "FirestoreProvider"

    @Volatile
    private var configuredDatabaseId: String? = null

    @Volatile
    private var persistenceConfigured: Boolean = false

    fun getDatabase(context: Context): FirebaseFirestore {
        val databaseId = AppConfig.resolveFirestoreDatabaseId(context)
        val firestore = FirebaseFirestore.getInstance(databaseId)
        if (configuredDatabaseId != databaseId) {
            synchronized(this) {
                if (configuredDatabaseId != databaseId) {
                    runCatching {
                        val persistentCache = PersistentCacheSettings.newBuilder()
                            .setSizeBytes(AppConfig.OFFLINE_CACHE_SIZE_BYTES)
                            .build()
                        val settings = FirebaseFirestoreSettings.Builder()
                            .setLocalCacheSettings(persistentCache)
                            .build()
                        firestore.firestoreSettings = settings
                        persistenceConfigured = true
                        Log.i(TAG, "Firestore persistent offline cache configured for $databaseId")
                    }.onFailure { err ->
                        // May throw IllegalStateException if Firestore was already accessed elsewhere
                        Log.w(TAG, "Firestore settings skipped (already active): ${err.message}")
                        persistenceConfigured = firestore.firestoreSettings.cacheSettings is PersistentCacheSettings
                    }
                    configuredDatabaseId = databaseId
                }
            }
        }
        return firestore
    }

    fun isPersistenceEnabled(firestore: FirebaseFirestore): Boolean =
        persistenceConfigured || firestore.firestoreSettings.cacheSettings is PersistentCacheSettings
}
