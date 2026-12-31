package com.example.services

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

sealed interface GoogleSignInOutcome {
    data class Success(val uid: String, val email: String?, val displayName: String?) : GoogleSignInOutcome
    data object Cancelled : GoogleSignInOutcome
    data class Failure(val message: String) : GoogleSignInOutcome
}

object GoogleCredentialSignInHelper {
    private const val TAG = "Auth"

    /**
     * Interactive Google Sign-In using Jetpack Credential Manager.
     * Supplies strictly ONE option per GetCredentialRequest for API 36 sheet responsiveness.
     */
    suspend fun signInInteractive(
        context: Context,
        auth: FirebaseAuth,
    ): GoogleSignInOutcome {
        val activity = context.findActivity()
            ?: return GoogleSignInOutcome.Failure("Unable to launch Google Sign-In without an Activity context.")
        val clientId = runCatching { context.getString(R.string.default_web_client_id) }
            .getOrElse {
                return GoogleSignInOutcome.Failure("Google Sign-In configuration missing (default_web_client_id).")
            }

        val credentialManager = CredentialManager.create(context)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authResult = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                val user = authResult.user
                    ?: return GoogleSignInOutcome.Failure("Firebase authentication returned no user.")
                GoogleSignInOutcome.Success(
                    uid = user.uid,
                    email = user.email,
                    displayName = user.displayName,
                )
            } else {
                GoogleSignInOutcome.Failure("Unexpected credential type received.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            GoogleSignInOutcome.Cancelled
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed: ${e.localizedMessage}")
            GoogleSignInOutcome.Failure(e.localizedMessage ?: "Google Sign-In failed.")
        }
    }

    suspend fun clearCredentialsAndSignOut(
        context: Context,
        auth: FirebaseAuth,
    ) {
        withContext(NonCancellable) {
            val credentialManager = runCatching { CredentialManager.create(context) }.getOrNull()
            try {
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                auth.signOut()
            }
        }
    }
}
