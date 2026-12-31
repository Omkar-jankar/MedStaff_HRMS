package com.example.services

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Phase 1 Firebase Authentication SDK preparation layer.
 * Exposes reactive session state for future Phase 2 Google Sign-In (Credential Manager) wiring.
 * Login UI and public registration are intentionally excluded in Phase 1.
 */
class AuthSessionPreparation(private val auth: FirebaseAuth) {
    val currentUser: FirebaseUser?
        get() = auth.currentUser

    val authState: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    fun isSdkReady(): Boolean = auth.app.name.isNotBlank()
}
